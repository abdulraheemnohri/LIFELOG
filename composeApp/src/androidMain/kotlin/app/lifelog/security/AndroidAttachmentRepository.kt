package app.lifelog.security

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import app.lifelog.data.LifelogRoomDatabaseProvider
import app.lifelog.data.RoomMediaAttachment
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.util.UUID

data class AndroidAttachmentMetadata(
    val id: String,
    val diaryEntryId: String,
    val displayName: String,
    val mimeType: String,
    val sizeBytes: Long,
    val createdAtEpochMillis: Long
)

/** Plain attachment payload exists only in memory inside an already-encrypted backup flow. */
class AttachmentBackupConflictException(message: String) : IllegalStateException(message)

data class AndroidAttachmentBackupItem(
    val id: String,
    val diaryEntryId: String,
    val displayName: String,
    val mimeType: String,
    val createdAtEpochMillis: Long,
    val bytes: ByteArray
)

data class AndroidAttachmentStorageReport(
    val attachmentCount: Int,
    val totalPlaintextBytes: Long,
    val removedMissingFileRows: Int,
    val removedOrphanedFiles: Int
)

/** Minimal attachment operations required by the encrypted backup restore transaction. */
interface AndroidBackupRestoreRepository {
    suspend fun restoreFromBackup(item: AndroidAttachmentBackupItem): Boolean
    suspend fun delete(attachmentId: String)
}

/**
 * Coordinates encrypted file bytes and encrypted attachment metadata.
 * Diary content, display names and MIME types are never persisted as plaintext metadata.
 */
class AndroidAttachmentRepository(
    context: Context,
    private val vault: VaultEncryptedDiaryRepository,
    private val store: AndroidEncryptedAttachmentStore = AndroidEncryptedAttachmentStore(context, vault)
) : AndroidBackupRestoreRepository {
    private val appContext = context.applicationContext
    private val dao = LifelogRoomDatabaseProvider.get(context).diaryDao()

    /**
     * Imports a document-provider URI without persisting the source URI or plaintext file.
     * Reads are bounded before allocating the final byte array.
     */
    suspend fun addFromUri(diaryEntryId: String, uri: Uri): AndroidAttachmentMetadata =
        withContext(Dispatchers.IO) {
            val resolver = appContext.contentResolver
            val displayName = runCatching {
                resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                    if (cursor.moveToFirst()) cursor.getString(0) else null
                }
            }.getOrNull()?.take(240)?.takeIf { it.isNotBlank() } ?: "Attachment"
            val mimeType = resolver.getType(uri)?.take(160) ?: "application/octet-stream"
            val input = resolver.openInputStream(uri) ?: error("Could not open the selected attachment.")
            val bytes = input.use { stream ->
                val output = ByteArrayOutputStream()
                val buffer = ByteArray(32 * 1024)
                var total = 0
                try {
                    while (true) {
                        val count = stream.read(buffer)
                        if (count < 0) break
                        total += count
                        require(total <= MAX_ATTACHMENT_BYTES) { "Attachment exceeds the 25 MiB limit." }
                        output.write(buffer, 0, count)
                    }
                    output.toByteArray()
                } finally {
                    buffer.fill(0)
                }
            }
            try {
                add(diaryEntryId, displayName, mimeType, bytes)
            } finally {
                bytes.fill(0)
            }
        }

    suspend fun add(
        diaryEntryId: String,
        displayName: String,
        mimeType: String,
        bytes: ByteArray
    ): AndroidAttachmentMetadata {
        require(diaryEntryId.isNotBlank() && diaryEntryId.length <= 200)
        require(displayName.isNotBlank() && displayName.length <= 240)
        require(mimeType.isNotBlank() && mimeType.length <= 160)
        require(bytes.isNotEmpty() && bytes.size <= MAX_ATTACHMENT_BYTES)
        val id = UUID.randomUUID().toString()
        val createdAt = System.currentTimeMillis()
        val metadata = AndroidAttachmentMetadata(id, diaryEntryId, displayName, mimeType, bytes.size.toLong(), createdAt)
        val metadataPlaintext = encodeMetadata(metadata)
        val encryptedMetadata = try {
            vault.encryptAttachment(metadataId(id), metadataPlaintext)
        } finally {
            metadataPlaintext.fill(0)
        }
        store.save(id, bytes)
        try {
            dao.insertAttachment(
                RoomMediaAttachment(
                    id = id,
                    diaryEntryId = diaryEntryId,
                    metadataCiphertext = encryptedMetadata,
                    createdAt = createdAt.toString()
                )
            )
        } catch (error: Exception) {
            store.delete(id)
            throw error
        } finally {
            encryptedMetadata.fill(0)
        }
        return metadata
    }

    suspend fun list(diaryEntryId: String): List<AndroidAttachmentMetadata> {
        require(diaryEntryId.isNotBlank() && diaryEntryId.length <= 200)
        return dao.listAttachments(diaryEntryId).map { row ->
            val plaintext = vault.decryptAttachment(metadataId(row.id), row.metadataCiphertext)
            try {
                decodeMetadata(row.id, row.diaryEntryId, plaintext)
            } finally {
                plaintext.fill(0)
                row.metadataCiphertext.fill(0)
            }
        }
    }

    /** Read-only listing across diary entries; skips missing media without mutating the index. */
    suspend fun listAll(): List<AndroidAttachmentMetadata> = withContext(Dispatchers.IO) {
        check(vault.isUnlocked) { "Unlock the LIFELOG vault before browsing attachments." }
        dao.listAllAttachments().mapNotNull { row ->
            try {
                if (!store.exists(row.id)) return@mapNotNull null
                val plaintext = vault.decryptAttachment(metadataId(row.id), row.metadataCiphertext)
                try {
                    decodeMetadata(row.id, row.diaryEntryId, plaintext)
                } finally {
                    plaintext.fill(0)
                }
            } finally {
                row.metadataCiphertext.fill(0)
            }
        }
    }

    suspend fun read(attachmentId: String): ByteArray {
        val row = requireKnown(attachmentId)
        val metadataPlaintext = vault.decryptAttachment(metadataId(row.id), row.metadataCiphertext)
        val metadata = try {
            decodeMetadata(row.id, row.diaryEntryId, metadataPlaintext)
        } finally {
            metadataPlaintext.fill(0)
        }
        val content = store.read(attachmentId)
        if (content.size.toLong() != metadata.sizeBytes) {
            content.fill(0)
            throw IllegalStateException("Attachment size does not match its authenticated metadata.")
        }
        return content
    }

    /**
     * Removes metadata rows whose encrypted media file is missing. Safe to call after
     * interrupted writes/restores; it never silently recreates or overwrites media.
     */
    suspend fun reconcileEntry(diaryEntryId: String): Int {
        require(diaryEntryId.isNotBlank() && diaryEntryId.length <= 200)
        var removed = 0
        dao.listAttachments(diaryEntryId).forEach { row ->
            if (!store.exists(row.id)) {
                dao.deleteAttachment(row.id)
                row.metadataCiphertext.fill(0)
                removed++
            }
        }
        return removed
    }

    override suspend fun delete(attachmentId: String) {
        val row = requireKnown(attachmentId)
        check(store.delete(attachmentId)) { "Could not delete encrypted attachment file." }
        dao.deleteAttachment(row.id)
        row.metadataCiphertext.fill(0)
    }

    suspend fun deleteAllForEntry(diaryEntryId: String) {
        val rows = dao.listAttachments(diaryEntryId)
        rows.forEach { row ->
            check(store.delete(row.id)) { "Could not delete encrypted attachment file ${row.id}." }
            dao.deleteAttachment(row.id)
            row.metadataCiphertext.fill(0)
        }
    }

    /**
     * Reconciles encrypted media files against the encrypted metadata index and reports
     * current logical storage usage. Orphan files are removed only after a 24-hour grace
     * period so an interrupted or concurrent write is not mistaken for abandoned data.
     */
    suspend fun repairStorageAndGetReport(): AndroidAttachmentStorageReport = withContext(Dispatchers.IO) {
        check(vault.isUnlocked) { "Unlock the LIFELOG vault before managing encrypted attachments." }
        val rows = dao.listAllAttachments()
        val knownIds = mutableSetOf<String>()
        var removedRows = 0
        rows.forEach { row ->
            try {
                if (store.exists(row.id)) {
                    knownIds += row.id
                } else {
                    dao.deleteAttachment(row.id)
                    removedRows++
                }
            } finally {
                row.metadataCiphertext.fill(0)
            }
        }
        val removedFiles = store.removeOrphanedFiles(knownIds)
        val currentRows = dao.listAllAttachments()
        var totalBytes = 0L
        currentRows.forEach { row ->
            try {
                val plaintext = vault.decryptAttachment(metadataId(row.id), row.metadataCiphertext)
                val metadata = try {
                    decodeMetadata(row.id, row.diaryEntryId, plaintext)
                } finally {
                    plaintext.fill(0)
                }
                totalBytes += metadata.sizeBytes
            } finally {
                row.metadataCiphertext.fill(0)
            }
        }
        AndroidAttachmentStorageReport(
            attachmentCount = currentRows.size,
            totalPlaintextBytes = totalBytes,
            removedMissingFileRows = removedRows,
            removedOrphanedFiles = removedFiles
        )
    }

    /** Exports every attachment as bounded plaintext bytes for immediate archive encryption. */
    suspend fun exportAllForBackup(
        include: (AndroidAttachmentMetadata) -> Boolean = { true }
    ): List<AndroidAttachmentBackupItem> {
        val output = mutableListOf<AndroidAttachmentBackupItem>()
        var totalBytes = 0L
        try {
            dao.listAllAttachments().forEach { row ->
                try {
                    val metadataPlaintext = vault.decryptAttachment(metadataId(row.id), row.metadataCiphertext)
                    val metadata = try {
                        decodeMetadata(row.id, row.diaryEntryId, metadataPlaintext)
                    } finally {
                        metadataPlaintext.fill(0)
                    }
                    if (include(metadata)) {
                        require(output.size < MAX_BACKUP_ATTACHMENT_COUNT) {
                            "Backup contains more than 5,000 attachments."
                        }
                        val bytes = read(row.id)
                        try {
                            require(totalBytes + bytes.size <= MAX_TOTAL_BACKUP_ATTACHMENT_BYTES) {
                                "Total attachment data exceeds the 120 MiB backup/sync limit."
                            }
                            totalBytes += bytes.size
                            output += AndroidAttachmentBackupItem(
                                id = metadata.id,
                                diaryEntryId = metadata.diaryEntryId,
                                displayName = metadata.displayName,
                                mimeType = metadata.mimeType,
                                createdAtEpochMillis = metadata.createdAtEpochMillis,
                                bytes = bytes
                            )
                        } catch (failure: Throwable) {
                            bytes.fill(0)
                            throw failure
                        }
                    }
                } finally {
                    row.metadataCiphertext.fill(0)
                }
            }
            return output
        } catch (failure: Throwable) {
            output.forEach { it.bytes.fill(0) }
            throw failure
        }
    }

    /** Restores one attachment without overwriting an existing ID or orphaned encrypted file. */
    override suspend fun restoreFromBackup(item: AndroidAttachmentBackupItem): Boolean {
        require(item.id.isNotBlank() && item.id.length <= 200)
        require(item.diaryEntryId.isNotBlank() && item.diaryEntryId.length <= 200)
        require(item.displayName.isNotBlank() && item.displayName.length <= 240)
        require(item.mimeType.isNotBlank() && item.mimeType.length <= 160)
        require(item.bytes.isNotEmpty() && item.bytes.size <= MAX_ATTACHMENT_BYTES)
        val existing = dao.findAttachment(item.id)
        if (existing != null) {
            val metadataPlaintext = try {
                vault.decryptAttachment(metadataId(item.id), existing.metadataCiphertext)
            } finally {
                existing.metadataCiphertext.fill(0)
            }
            val existingMetadata = try {
                decodeMetadata(existing.id, existing.diaryEntryId, metadataPlaintext)
            } finally {
                metadataPlaintext.fill(0)
            }
            val existingBytes = read(item.id)
            val identical = try {
                existingMetadata.diaryEntryId == item.diaryEntryId &&
                    existingMetadata.displayName == item.displayName &&
                    existingMetadata.mimeType == item.mimeType &&
                    existingMetadata.createdAtEpochMillis == item.createdAtEpochMillis &&
                    existingMetadata.sizeBytes == item.bytes.size.toLong() &&
                    existingBytes.contentEquals(item.bytes)
            } finally {
                existingBytes.fill(0)
            }
            if (identical) return false
            throw AttachmentBackupConflictException("Attachment ID already exists with different content.")
        }
        if (store.exists(item.id)) {
            throw AttachmentBackupConflictException("An encrypted file already exists for this attachment ID.")
        }
        val metadata = AndroidAttachmentMetadata(
            item.id, item.diaryEntryId, item.displayName, item.mimeType,
            item.bytes.size.toLong(), item.createdAtEpochMillis
        )
        val metadataPlaintext = encodeMetadata(metadata)
        val encryptedMetadata = try {
            vault.encryptAttachment(metadataId(item.id), metadataPlaintext)
        } finally {
            metadataPlaintext.fill(0)
        }
        store.save(item.id, item.bytes)
        try {
            dao.insertAttachment(
                RoomMediaAttachment(
                    id = item.id,
                    diaryEntryId = item.diaryEntryId,
                    metadataCiphertext = encryptedMetadata,
                    createdAt = item.createdAtEpochMillis.toString()
                )
            )
            return true
        } catch (failure: Throwable) {
            store.delete(item.id)
            throw failure
        } finally {
            encryptedMetadata.fill(0)
        }
    }

    private suspend fun requireKnown(id: String): RoomMediaAttachment {
        require(id.isNotBlank() && id.length <= 200)
        return dao.findAttachment(id) ?: throw IllegalArgumentException("Attachment metadata was not found.")
    }

    private fun encodeMetadata(metadata: AndroidAttachmentMetadata): ByteArray {
        val output = ByteArrayOutputStream()
        DataOutputStream(output).use { data ->
            data.writeInt(METADATA_VERSION)
            data.writeUTF(metadata.displayName)
            data.writeUTF(metadata.mimeType)
            data.writeLong(metadata.sizeBytes)
            data.writeLong(metadata.createdAtEpochMillis)
        }
        return output.toByteArray()
    }

    private fun decodeMetadata(id: String, entryId: String, bytes: ByteArray): AndroidAttachmentMetadata {
        DataInputStream(ByteArrayInputStream(bytes)).use { data ->
            require(data.readInt() == METADATA_VERSION) { "Unsupported attachment metadata version." }
            val name = data.readUTF()
            val mime = data.readUTF()
            val size = data.readLong()
            val created = data.readLong()
            require(data.available() == 0 && name.isNotBlank() && mime.isNotBlank())
            require(size in 1..MAX_ATTACHMENT_BYTES.toLong())
            return AndroidAttachmentMetadata(id, entryId, name, mime, size, created)
        }
    }

    private fun metadataId(id: String) = "$id:metadata"

    private companion object {
        const val METADATA_VERSION = 1
        const val MAX_ATTACHMENT_BYTES = 25 * 1024 * 1024
        const val MAX_BACKUP_ATTACHMENT_COUNT = 5_000
        const val MAX_TOTAL_BACKUP_ATTACHMENT_BYTES = 120 * 1024 * 1024
    }
}
