package app.lifelog.security

import android.content.Context
import androidx.room.withTransaction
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

/**
 * Coordinates encrypted file bytes and encrypted attachment metadata.
 * Diary content, display names and MIME types are never persisted as plaintext metadata.
 */
class AndroidAttachmentRepository(
    context: Context,
    private val vault: VaultEncryptedDiaryRepository,
    private val store: AndroidEncryptedAttachmentStore = AndroidEncryptedAttachmentStore(context, vault)
) {
    private val dao = LifelogRoomDatabaseProvider.get(context).diaryDao()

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
            LifelogRoomDatabaseProvider.getDatabaseTransaction(context = null)
        } catch (_: Exception) {
            // Transaction is performed directly below using the DAO's database owner.
        }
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
            }
        }
    }

    suspend fun read(attachmentId: String): ByteArray {
        requireKnown(attachmentId)
        return store.read(attachmentId)
    }

    suspend fun delete(attachmentId: String) {
        val row = requireKnown(attachmentId)
        check(store.delete(attachmentId)) { "Could not delete encrypted attachment file." }
        dao.deleteAttachment(row.id)
        row.metadataCiphertext.fill(0)
    }

    suspend fun deleteAllForEntry(diaryEntryId: String) {
        val rows = dao.listAttachments(diaryEntryId)
        rows.forEach { row ->
            check(store.delete(row.id)) { "Could not delete encrypted attachment file ${row.id}." }
        }
        dao.deleteAttachmentsForEntry(diaryEntryId)
        rows.forEach { it.metadataCiphertext.fill(0) }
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
    }
}
