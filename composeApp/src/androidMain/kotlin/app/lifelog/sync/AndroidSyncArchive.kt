package app.lifelog.sync

import app.lifelog.data.DiaryRepository
import app.lifelog.domain.DiaryEntry
import app.lifelog.domain.FeatureRecord
import app.lifelog.domain.LifelogFeature
import app.lifelog.domain.Mood
import app.lifelog.security.AndroidAttachmentBackupItem
import app.lifelog.security.AndroidAttachmentRepository
import app.lifelog.security.AndroidBackupRestoreRepository
import kotlinx.datetime.Clock
import kotlinx.datetime.Instant
import org.bouncycastle.crypto.generators.Argon2BytesGenerator
import org.bouncycastle.crypto.params.Argon2Parameters
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

data class SyncArchiveSnapshot(
    val exportedAt: Instant,
    val entries: List<DiaryEntry>,
    val featureRecords: List<FeatureRecord>,
    val attachments: List<AndroidAttachmentBackupItem> = emptyList()
)

data class SyncImportResult(
    val importedEntries: Int,
    val importedFeatureRecords: Int,
    val unchangedRecords: Int,
    val conflictingRecordIds: List<String>,
    val importedAttachments: Int = 0,
    val unchangedAttachments: Int = 0,
    val conflictingAttachmentIds: List<String> = emptyList()
)

/**
 * Android-first sync archive service. The archive is independent of Room and SQLDelight.
 * The pairing secret is used only to derive a one-time archive key; the vault master key
 * is never exported. Windows must implement this exact binary format before cross-platform sync.
 */
data class EncryptedBackupVerificationReport(
    val exportedAt: Instant,
    val diaryEntries: Int,
    val workspaceRecords: Int,
    val attachments: Int,
    val attachmentBytes: Long
)

/**
 * Authenticates and fully parses an encrypted backup without writing to the destination.
 * A successful report means the envelope and archive structure were verified; it does not
 * prove that a future restore will fit available storage or that platform attachment I/O will succeed.
 */
class AndroidSyncArchiveService {
    suspend fun verifyEncryptedBackup(
        encryptedBackup: ByteArray,
        backupPassphrase: CharArray
    ): EncryptedBackupVerificationReport {
        val snapshot = try {
            val plain = SyncArchiveCrypto.decrypt(encryptedBackup, backupPassphrase)
            try {
                SyncArchiveCodec.decode(plain)
            } finally {
                plain.fill(0)
            }
        } finally {
            backupPassphrase.fill(Char.MIN_VALUE)
        }
        try {
            return EncryptedBackupVerificationReport(
                exportedAt = snapshot.exportedAt,
                diaryEntries = snapshot.entries.size,
                workspaceRecords = snapshot.featureRecords.size,
                attachments = snapshot.attachments.size,
                attachmentBytes = snapshot.attachments.sumOf { it.bytes.size.toLong() }
            )
        } finally {
            snapshot.attachments.forEach { it.bytes.fill(0) }
        }
    }

    suspend fun exportEncryptedArchive(
        repository: DiaryRepository,
        pairingSecret: CharArray,
        attachmentRepository: AndroidAttachmentRepository? = null
    ): ByteArray {
        var plain: ByteArray? = null
        try {
            val archive = exportArchiveForAuthenticatedSession(repository, attachmentRepository)
            plain = archive
            return SyncArchiveCrypto.encrypt(archive, pairingSecret)
        } finally {
            plain?.fill(0)
            pairingSecret.fill(Char.MIN_VALUE)
        }
    }

    /** Export records and encrypted-at-rest attachments inside one authenticated backup envelope. */
    suspend fun exportEncryptedBackup(
        repository: DiaryRepository,
        backupPassphrase: CharArray,
        attachmentRepository: AndroidAttachmentRepository? = null
    ): ByteArray {
        var attachments: List<AndroidAttachmentBackupItem> = emptyList()
        try {
            attachments = attachmentRepository?.exportAllForBackup().orEmpty()
            val snapshot = SyncArchiveSnapshot(
                exportedAt = Clock.System.now(),
                entries = repository.listEntries(),
                featureRecords = repository.listFeatureRecords(),
                attachments = attachments
            )
            val plain = SyncArchiveCodec.encode(snapshot)
            return try {
                SyncArchiveCrypto.encrypt(plain, backupPassphrase)
            } finally {
                plain.fill(0)
            }
        } finally {
            attachments.forEach { it.bytes.fill(0) }
            backupPassphrase.fill(Char.MIN_VALUE)
        }
    }

    /** Restore additively; existing records/files are never overwritten. */
    suspend fun importEncryptedBackup(
        repository: DiaryRepository,
        encryptedBackup: ByteArray,
        backupPassphrase: CharArray,
        attachmentRepository: AndroidBackupRestoreRepository? = null
    ): SyncImportResult {
        val snapshot = try {
            val plain = SyncArchiveCrypto.decrypt(encryptedBackup, backupPassphrase)
            try {
                SyncArchiveCodec.decode(plain)
            } finally {
                plain.fill(0)
            }
        } finally {
            backupPassphrase.fill(Char.MIN_VALUE)
        }
        try {
            require(snapshot.attachments.isEmpty() || attachmentRepository != null) {
                "This backup contains attachments. Restore it while the unlocked Android vault is available."
            }
            val preRestoreEntryIds = repository.listEntries().mapTo(hashSetOf()) { it.id }
            val preRestoreFeatureIds = repository.listFeatureRecords().mapTo(hashSetOf()) { it.id }
            val records = importSnapshot(repository, snapshot, applySyncSelection = false)
            if (snapshot.attachments.isEmpty()) return records
            val activeAttachmentRepository = requireNotNull(attachmentRepository)
            val conflictingParents = records.conflictingRecordIds.toSet()
            val importedEntryIds = snapshot.entries.map { it.id }.filterNot { it in preRestoreEntryIds }
            val importedFeatureIds = snapshot.featureRecords.map { it.id }.filterNot { it in preRestoreFeatureIds }
            val importedIds = mutableListOf<String>()
            val conflicts = mutableListOf<String>()
            var unchanged = 0
            try {
                snapshot.attachments.forEach { item ->
                    if (item.diaryEntryId in conflictingParents) {
                        conflicts += item.id
                    } else {
                        try {
                            val restored = activeAttachmentRepository.restoreFromBackup(item)
                            if (restored) importedIds += item.id else unchanged++
                        } catch (_: app.lifelog.security.AttachmentBackupConflictException) {
                            conflicts += item.id
                        }
                    }
                }
            } catch (failure: Throwable) {
                val rollbackFailures = mutableListOf<Throwable>()
                importedIds.asReversed().forEach { id ->
                    runCatching { activeAttachmentRepository.delete(id) }.onFailure(rollbackFailures::add)
                }
                importedFeatureIds.asReversed().forEach { id ->
                    runCatching { repository.deleteFeatureRecord(id) }.onFailure(rollbackFailures::add)
                }
                importedEntryIds.asReversed().forEach { id ->
                    runCatching { repository.deleteEntry(id) }.onFailure(rollbackFailures::add)
                }
                rollbackFailures.forEach(failure::addSuppressed)
                throw IllegalStateException(
                    if (rollbackFailures.isEmpty()) "Backup restore failed. Newly imported records and attachments were rolled back."
                    else "Backup restore failed and rollback was incomplete; ${rollbackFailures.size} cleanup operation(s) failed. Review local records and attachments before retrying.",
                    failure
                )
            }
            return records.copy(
                importedAttachments = importedIds.size,
                unchangedAttachments = unchanged,
                conflictingAttachmentIds = conflicts
            )
        } finally {
            snapshot.attachments.forEach { it.bytes.fill(0) }
        }
    }

    /**
     * Imports only new records. Identical IDs/content are ignored. Same-ID/different-content
     * records are reported as conflicts and are never silently overwritten.
     */
    /**
     * Produces the versioned LIFEARCH payload for an already-authenticated encrypted session.
     * The returned bytes are plaintext and MUST only be passed to AndroidAuthenticatedSyncSession.
     * Callers must clear the returned array after transfer.
     */
    suspend fun exportArchiveForAuthenticatedSession(
        repository: DiaryRepository,
        attachmentRepository: AndroidAttachmentRepository? = null
    ): ByteArray {
        val settings = repository.readSettings()
        val entries = if (settings.syncEnabled("sync.content.diary", true)) repository.listEntries() else emptyList()
        val selectedEntryIds = entries.mapTo(hashSetOf()) { it.id }
        val includePhotos = settings.syncEnabled("sync.content.photos", false)
        val includeVideos = settings.syncEnabled("sync.content.videos", false)
        val includeVoice = settings.syncEnabled("sync.content.voice", false)
        val includeOther = settings.syncEnabled("sync.content.attachments", false)
        val wantsAttachments = includePhotos || includeVideos || includeVoice || includeOther
        require(!wantsAttachments || attachmentRepository != null) {
            "Attachment sync is enabled, but the unlocked Android vault is unavailable. Unlock LIFELOG and retry."
        }
        var selectedAttachments: List<AndroidAttachmentBackupItem> = emptyList()
        try {
            if (wantsAttachments) {
                selectedAttachments = requireNotNull(attachmentRepository).exportAllForBackup { metadata ->
                    isAttachmentSelectedForSync(
                        metadata.mimeType,
                        parentDiaryEntryIncluded = metadata.diaryEntryId in selectedEntryIds,
                        settings = settings
                    )
                }
            }
            val snapshot = SyncArchiveSnapshot(
                exportedAt = Clock.System.now(),
                entries = entries,
                featureRecords = repository.listFeatureRecords().filter { it.isSelectedForSync(settings) },
                attachments = selectedAttachments
            )
            return SyncArchiveCodec.encode(snapshot)
        } finally {
            selectedAttachments.forEach { it.bytes.fill(0) }
        }
    }

    /** Imports a LIFEARCH payload received inside the authenticated encrypted session. */
    suspend fun importArchiveFromAuthenticatedSession(
        repository: DiaryRepository,
        archive: ByteArray,
        attachmentRepository: AndroidAttachmentRepository? = null
    ): SyncImportResult {
        val snapshot = SyncArchiveCodec.decode(archive)
        try {
            val selected = snapshot.filterBySyncSelection(repository.readSettings())
            val records = importSnapshot(repository, selected, applySyncSelection = false)
            if (selected.attachments.isEmpty()) return records
            requireNotNull(attachmentRepository) {
                "The incoming sync contains attachments. Unlock the Android vault before importing media."
            }
            return importSelectedAttachments(repository, selected, records, attachmentRepository)
        } finally {
            snapshot.attachments.forEach { it.bytes.fill(0) }
        }
    }

    /**
     * Imports only new records. Identical IDs/content are ignored. Same-ID/different-content
     * records are reported as conflicts and are never silently overwritten.
     */
    suspend fun importEncryptedArchive(
        repository: DiaryRepository,
        encryptedArchive: ByteArray,
        pairingSecret: CharArray,
        attachmentRepository: AndroidAttachmentRepository? = null
    ): SyncImportResult {
        val snapshot = try {
            val plain = SyncArchiveCrypto.decrypt(encryptedArchive, pairingSecret)
            try {
                SyncArchiveCodec.decode(plain)
            } finally {
                plain.fill(0)
            }
        } finally {
            pairingSecret.fill(Char.MIN_VALUE)
        }
        try {
            val selected = snapshot.filterBySyncSelection(repository.readSettings())
            val records = importSnapshot(repository, selected, applySyncSelection = false)
            if (selected.attachments.isEmpty()) return records
            requireNotNull(attachmentRepository) {
                "The incoming encrypted archive contains attachments. Unlock the Android vault before importing media."
            }
            return importSelectedAttachments(repository, selected, records, attachmentRepository)
        } finally {
            snapshot.attachments.forEach { it.bytes.fill(0) }
        }
    }

    private suspend fun importSelectedAttachments(
        repository: DiaryRepository,
        snapshot: SyncArchiveSnapshot,
        records: SyncImportResult,
        attachmentRepository: AndroidAttachmentRepository
    ): SyncImportResult {
        val conflictingParents = records.conflictingRecordIds.toSet()
        val availableParents = repository.listEntries().mapTo(hashSetOf()) { it.id }
        val importedIds = mutableListOf<String>()
        val conflicts = mutableListOf<String>()
        var unchanged = 0
        try {
            snapshot.attachments.forEach { item ->
                if (item.diaryEntryId in conflictingParents || item.diaryEntryId !in availableParents) {
                    conflicts += item.id
                } else {
                    try {
                        if (attachmentRepository.restoreFromBackup(item)) importedIds += item.id
                        else unchanged++
                    } catch (_: app.lifelog.security.AttachmentBackupConflictException) {
                        conflicts += item.id
                    }
                }
            }
        } catch (failure: Throwable) {
            val rollbackFailures = mutableListOf<Throwable>()
            importedIds.asReversed().forEach { id ->
                runCatching { attachmentRepository.delete(id) }.onFailure { rollbackFailures += it }
            }
            rollbackFailures.forEach(failure::addSuppressed)
            throw IllegalStateException(
                if (rollbackFailures.isEmpty()) "Attachment sync failed. Newly imported media was rolled back."
                else "Attachment sync failed and rollback was incomplete; review local attachments before retrying.",
                failure
            )
        }
        return records.copy(
            importedAttachments = importedIds.size,
            unchangedAttachments = unchanged,
            conflictingAttachmentIds = conflicts
        )
    }

    private suspend fun importSnapshot(
        repository: DiaryRepository,
        snapshot: SyncArchiveSnapshot,
        applySyncSelection: Boolean = true
    ): SyncImportResult {
        val selectedSnapshot = if (applySyncSelection) snapshot.filterBySyncSelection(repository.readSettings()) else snapshot
        val existingEntries = repository.listEntries().associateBy { it.id }
        val existingFeatures = repository.listFeatureRecords().associateBy { it.id }
        val newEntries = mutableListOf<DiaryEntry>()
        val newFeatures = mutableListOf<FeatureRecord>()
        val conflicts = linkedSetOf<String>()
        var unchanged = 0

        selectedSnapshot.entries.forEach { incoming ->
            val current = existingEntries[incoming.id]
            when {
                current == null -> newEntries += incoming
                current == incoming -> unchanged++
                else -> conflicts += incoming.id
            }
        }
        selectedSnapshot.featureRecords.forEach { incoming ->
            val current = existingFeatures[incoming.id]
            when {
                current == null -> newFeatures += incoming
                current == incoming -> unchanged++
                else -> conflicts += incoming.id
            }
        }

        val savedEntryIds = mutableListOf<String>()
        val savedFeatureIds = mutableListOf<String>()
        try {
            newEntries.forEach {
                // Register before the write: a repository may persist and then throw.
                savedEntryIds += it.id
                repository.saveEntry(it)
            }
            newFeatures.forEach {
                savedFeatureIds += it.id
                repository.saveFeatureRecord(it)
            }
        } catch (failure: Throwable) {
            // Existing records are never updated. Report every rollback failure explicitly.
            val rollbackFailures = mutableListOf<Throwable>()
            savedFeatureIds.asReversed().forEach { id ->
                runCatching { repository.deleteFeatureRecord(id) }.onFailure { rollbackFailures += it }
            }
            savedEntryIds.asReversed().forEach { id ->
                runCatching { repository.deleteEntry(id) }.onFailure(rollbackFailures::add)
            }
            rollbackFailures.forEach(failure::addSuppressed)
            val message = if (rollbackFailures.isEmpty()) {
                "Backup restore failed. Newly added records were rolled back."
            } else {
                "Backup restore failed and rollback was incomplete; " + rollbackFailures.size + " cleanup operation(s) also failed. Review local records before retrying."
            }
            val restoreFailure = IllegalStateException(message, failure)
            rollbackFailures.forEach { restoreFailure.addSuppressed(it) }
            throw restoreFailure
        }

        return SyncImportResult(
            importedEntries = savedEntryIds.size,
            importedFeatureRecords = savedFeatureIds.size,
            unchangedRecords = unchanged,
            conflictingRecordIds = conflicts.toList()
        )
    }
}

internal object SyncArchiveCrypto {
    private val random = SecureRandom()
    private val magic = byteArrayOf(0x4c, 0x49, 0x46, 0x45, 0x53, 0x59, 0x4e, 0x43) // LIFESYNC
    private const val VERSION = 1
    private const val SALT_SIZE = 16
    private const val NONCE_SIZE = 12
    private const val KEY_SIZE = 32
    private const val TAG_BITS = 128
    private const val MAX_ARCHIVE_BYTES = 128 * 1024 * 1024
    private val aadDomain = "LIFELOG|SYNC-ARCHIVE|v1".encodeToByteArray()

    fun encrypt(plain: ByteArray, pairingSecret: CharArray): ByteArray {
        var secret: ByteArray? = null
        var salt: ByteArray? = null
        var nonce: ByteArray? = null
        var key: ByteArray? = null
        try {
            require(plain.isNotEmpty() && plain.size <= MAX_ARCHIVE_BYTES - 64) { "Sync archive size is invalid." }
            val secretBytes = pairingSecret.concatToString().encodeToByteArray()
            secret = secretBytes
            require(secretBytes.size >= 12) { "Pairing passphrase must contain at least 12 UTF-8 bytes." }
            val saltBytes = ByteArray(SALT_SIZE).also(random::nextBytes)
            salt = saltBytes
            val nonceBytes = ByteArray(NONCE_SIZE).also(random::nextBytes)
            nonce = nonceBytes
            val keyBytes = deriveKey(secretBytes, saltBytes)
            key = keyBytes
            val aad = aadDomain + magic + byteArrayOf(VERSION.toByte()) + saltBytes
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(keyBytes, "AES"), GCMParameterSpec(TAG_BITS, nonceBytes))
            cipher.updateAAD(aad)
            val sealed = cipher.doFinal(plain)
            return magic + byteArrayOf(VERSION.toByte()) + saltBytes + nonceBytes + sealed
        } finally {
            pairingSecret.fill(Char.MIN_VALUE)
            secret?.fill(0)
            key?.fill(0)
            salt?.fill(0)
            nonce?.fill(0)
        }
    }

    fun decrypt(archive: ByteArray, pairingSecret: CharArray): ByteArray {
        var secret: ByteArray? = null
        var salt: ByteArray? = null
        var nonce: ByteArray? = null
        var sealed: ByteArray? = null
        var key: ByteArray? = null
        try {
            require(archive.size in (magic.size + 1 + SALT_SIZE + NONCE_SIZE + 16)..MAX_ARCHIVE_BYTES) {
                "Encrypted sync archive size is invalid."
            }
            require(archive.copyOfRange(0, magic.size).contentEquals(magic)) { "Not a LIFELOG sync archive." }
            require(archive[magic.size].toInt() == VERSION) { "Unsupported LIFELOG sync archive version." }
            val saltStart = magic.size + 1
            val nonceStart = saltStart + SALT_SIZE
            val sealedStart = nonceStart + NONCE_SIZE
            val saltBytes = archive.copyOfRange(saltStart, nonceStart)
            salt = saltBytes
            val nonceBytes = archive.copyOfRange(nonceStart, sealedStart)
            nonce = nonceBytes
            val sealedBytes = archive.copyOfRange(sealedStart, archive.size)
            sealed = sealedBytes
            val secretBytes = pairingSecret.concatToString().encodeToByteArray()
            secret = secretBytes
            require(secretBytes.size >= 12) { "Pairing passphrase must contain at least 12 UTF-8 bytes." }
            val keyBytes = deriveKey(secretBytes, saltBytes)
            key = keyBytes
            val aad = aadDomain + magic + byteArrayOf(VERSION.toByte()) + saltBytes
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(keyBytes, "AES"), GCMParameterSpec(TAG_BITS, nonceBytes))
            cipher.updateAAD(aad)
            return cipher.doFinal(sealedBytes)
        } finally {
            pairingSecret.fill(Char.MIN_VALUE)
            secret?.fill(0)
            key?.fill(0)
            salt?.fill(0)
            nonce?.fill(0)
            sealed?.fill(0)
        }
    }

    private fun deriveKey(secret: ByteArray, salt: ByteArray): ByteArray {
        val params = Argon2Parameters.Builder(Argon2Parameters.ARGON2_id)
            .withVersion(Argon2Parameters.ARGON2_VERSION_13)
            .withIterations(3)
            .withMemoryAsKB(65_536)
            .withParallelism(1)
            .withSalt(salt)
            .build()
        return ByteArray(KEY_SIZE).also { output ->
            Argon2BytesGenerator().apply { init(params) }.generateBytes(secret, output)
        }
    }
}

internal object SyncArchiveCodec {
    private val magic = byteArrayOf(0x4c, 0x49, 0x46, 0x45, 0x41, 0x52, 0x43, 0x48) // LIFEARCH
    private const val VERSION = 2
    private const val LEGACY_VERSION = 1
    private const val MAX_ARCHIVE_BYTES = 128 * 1024 * 1024 - 64
    private const val MAX_RECORDS = 100_000
    private const val MAX_ATTACHMENTS = 5_000
    private const val MAX_ATTACHMENT_BYTES = 25 * 1024 * 1024
    private const val MAX_TOTAL_ATTACHMENT_BYTES = 120 * 1024 * 1024
    private const val MAX_STRING_BYTES = 8 * 1024 * 1024
    private const val MAX_TAGS = 30

    private class ZeroingByteArrayOutputStream : ByteArrayOutputStream() {
        fun clear() {
            buf.fill(0)
            reset()
        }
    }

    fun encode(snapshot: SyncArchiveSnapshot): ByteArray {
        validateUniqueRecordIds(snapshot)
        require(snapshot.entries.size + snapshot.featureRecords.size <= MAX_RECORDS) { "Too many records in sync archive." }
        val buffer = ZeroingByteArrayOutputStream()
        try {
        DataOutputStream(buffer).use { out ->
            out.write(magic)
            out.writeInt(VERSION)
            writeString(out, snapshot.exportedAt.toString())
            out.writeInt(snapshot.entries.size)
            snapshot.entries.forEach { entry ->
                writeString(out, entry.id)
                writeString(out, entry.title)
                writeString(out, entry.body)
                writeString(out, entry.createdAt.toString())
                writeNullableString(out, entry.mood?.name)
                out.writeBoolean(entry.isFavorite)
                writeTags(out, entry.tags)
            }
            out.writeInt(snapshot.featureRecords.size)
            snapshot.featureRecords.forEach { record ->
                writeString(out, record.id)
                writeString(out, record.feature.name)
                writeString(out, record.title)
                writeString(out, record.body)
                writeString(out, record.createdAt.toString())
                writeNullableString(out, record.targetDate)
                writeString(out, record.status)
                writeTags(out, record.tags)
            }
            out.writeInt(snapshot.attachments.size)
            snapshot.attachments.forEach { attachment ->
                writeString(out, attachment.id)
                writeString(out, attachment.diaryEntryId)
                writeString(out, attachment.displayName)
                writeString(out, attachment.mimeType)
                out.writeLong(attachment.createdAtEpochMillis)
                out.writeInt(attachment.bytes.size)
                out.write(attachment.bytes)
            }
        }
        val encoded = buffer.toByteArray()
        if (encoded.size > MAX_ARCHIVE_BYTES) {
            encoded.fill(0)
            throw IllegalArgumentException("Uncompressed sync archive is too large.")
        }
        return encoded
        } finally {
            buffer.clear()
        }
    }

    fun decode(bytes: ByteArray): SyncArchiveSnapshot {
        require(bytes.size in 1..MAX_ARCHIVE_BYTES) { "Sync archive payload size is invalid." }
        DataInputStream(ByteArrayInputStream(bytes)).use { input ->
            val header = ByteArray(magic.size)
            input.readFully(header)
            require(header.contentEquals(magic)) { "Invalid LIFELOG archive header." }
            val archiveVersion = input.readInt()
            require(archiveVersion == LEGACY_VERSION || archiveVersion == VERSION) { "Unsupported LIFELOG archive version." }
            val exportedAt = Instant.parse(readString(input))
            val entryCount = input.readInt()
            require(entryCount in 0..MAX_RECORDS) { "Invalid diary record count." }
            val entries = List(entryCount) {
                DiaryEntry(
                    id = readString(input),
                    title = readString(input),
                    body = readString(input),
                    createdAt = Instant.parse(readString(input)),
                    mood = readNullableString(input)?.let(Mood::valueOf),
                    isFavorite = input.readBoolean(),
                    tags = readTags(input)
                )
            }
            val featureCount = input.readInt()
            require(featureCount >= 0 && entryCount + featureCount <= MAX_RECORDS) { "Invalid workspace record count." }
            val features = List(featureCount) {
                FeatureRecord(
                    id = readString(input),
                    feature = LifelogFeature.valueOf(readString(input)),
                    title = readString(input),
                    body = readString(input),
                    createdAt = Instant.parse(readString(input)),
                    targetDate = readNullableString(input),
                    status = readString(input),
                    tags = readTags(input)
                )
            }
            val attachments = mutableListOf<AndroidAttachmentBackupItem>()
            try {
                if (archiveVersion >= 2) {
                    val count = input.readInt()
                    require(count in 0..MAX_ATTACHMENTS) { "Invalid attachment count in LIFELOG archive." }
                    var totalBytes = 0L
                    repeat(count) {
                        val id = readString(input)
                        val diaryEntryId = readString(input)
                        val displayName = readString(input)
                        val mimeType = readString(input)
                        val createdAt = input.readLong()
                        val size = input.readInt()
                        require(size in 1..MAX_ATTACHMENT_BYTES && size <= input.available()) {
                            "Invalid or truncated attachment payload in LIFELOG archive."
                        }
                        totalBytes += size.toLong()
                        require(totalBytes <= MAX_TOTAL_ATTACHMENT_BYTES) {
                            "Total attachment data exceeds the 120 MiB backup safety limit."
                        }
                        val content = ByteArray(size)
                        input.readFully(content)
                        attachments += AndroidAttachmentBackupItem(id, diaryEntryId, displayName, mimeType, createdAt, content)
                    }
                }
                require(input.available() == 0) { "Unexpected trailing data in LIFELOG archive." }
                val snapshot = SyncArchiveSnapshot(exportedAt, entries, features, attachments.toList())
                validateUniqueRecordIds(snapshot)
                return snapshot
            } catch (failure: Throwable) {
                attachments.forEach { it.bytes.fill(0) }
                throw failure
            }
        }
    }

    private fun validateUniqueRecordIds(snapshot: SyncArchiveSnapshot) {
        val entryIds = snapshot.entries.map { it.id }
        require(entryIds.all { it.isNotBlank() }) { "Diary record IDs must not be blank." }
        require(entryIds.toSet().size == entryIds.size) { "Duplicate diary record IDs in sync archive." }

        val featureIds = snapshot.featureRecords.map { it.id }
        require(featureIds.all { it.isNotBlank() }) { "Workspace record IDs must not be blank." }
        require(featureIds.toSet().size == featureIds.size) { "Duplicate workspace record IDs in sync archive." }

        val attachmentIds = snapshot.attachments.map { it.id }
        require(attachmentIds.all { it.isNotBlank() && it.length <= 200 }) { "Attachment IDs must contain 1–200 characters." }
        require(attachmentIds.toSet().size == attachmentIds.size) { "Duplicate attachment IDs in LIFELOG archive." }
        val entryIdSet = entryIds.toSet()
        var totalBytes = 0L
        snapshot.attachments.forEach { item ->
            require(item.diaryEntryId in entryIdSet) { "Backup attachment references a missing diary entry." }
            require(item.displayName.isNotBlank() && item.displayName.length <= 240) { "Invalid attachment display name." }
            require(item.mimeType.isNotBlank() && item.mimeType.length <= 160) { "Invalid attachment MIME type." }
            require(item.bytes.size in 1..MAX_ATTACHMENT_BYTES) { "Attachment payload must be between 1 byte and 25 MiB." }
            totalBytes += item.bytes.size.toLong()
            require(totalBytes <= MAX_TOTAL_ATTACHMENT_BYTES) { "Total attachment data exceeds the 120 MiB backup safety limit." }
        }
        require(snapshot.attachments.size <= MAX_ATTACHMENTS) { "Too many attachments in LIFELOG archive." }
    }

    private fun writeTags(out: DataOutputStream, tags: List<String>) {
        require(tags.size <= MAX_TAGS) { "Too many tags in sync record." }
        out.writeInt(tags.size)
        tags.forEach { writeString(out, it) }
    }

    private fun readTags(input: DataInputStream): List<String> {
        val count = input.readInt()
        require(count in 0..MAX_TAGS) { "Invalid sync tag count." }
        return List(count) { readString(input) }
    }

    private fun writeNullableString(out: DataOutputStream, value: String?) {
        out.writeBoolean(value != null)
        if (value != null) writeString(out, value)
    }

    private fun readNullableString(input: DataInputStream): String? =
        if (input.readBoolean()) readString(input) else null

    private fun writeString(out: DataOutputStream, value: String) {
        val bytes = value.encodeToByteArray()
        try {
            require(bytes.size <= MAX_STRING_BYTES) { "A sync field is too large." }
            out.writeInt(bytes.size)
            out.write(bytes)
        } finally {
            bytes.fill(0)
        }
    }

    private fun readString(input: DataInputStream): String {
        val size = input.readInt()
        require(size in 0..MAX_STRING_BYTES) { "Invalid sync field length." }
        val bytes = ByteArray(size)
        input.readFully(bytes)
        return try {
            bytes.decodeToString(throwOnInvalidSequence = true)
        } finally {
            bytes.fill(0)
        }
    }
}


internal fun isAttachmentSelectedForSync(
    mimeType: String,
    parentDiaryEntryIncluded: Boolean,
    settings: Map<String, String>
): Boolean {
    if (!parentDiaryEntryIncluded) return false
    return when {
        mimeType.startsWith("image/", ignoreCase = true) -> settings.syncEnabled("sync.content.photos", false)
        mimeType.startsWith("video/", ignoreCase = true) -> settings.syncEnabled("sync.content.videos", false)
        mimeType.startsWith("audio/", ignoreCase = true) -> settings.syncEnabled("sync.content.voice", false)
        else -> settings.syncEnabled("sync.content.attachments", false)
    }
}

private fun Map<String, String>.syncEnabled(key: String, default: Boolean): Boolean =
    this[key]?.toBooleanStrictOrNull() ?: default

private fun FeatureRecord.isSelectedForSync(settings: Map<String, String>): Boolean =
    when (feature) {
        LifelogFeature.MOOD -> settings.syncEnabled("sync.content.mood", true)
        LifelogFeature.GOALS -> settings.syncEnabled("sync.content.goals", true)
        LifelogFeature.TIMELINE -> settings.syncEnabled("sync.content.timeline", true)
        LifelogFeature.CAPSULES -> settings.syncEnabled("sync.content.capsules", true)
        LifelogFeature.TRAVEL -> settings.syncEnabled("sync.content.travel", true)
        LifelogFeature.DREAMS -> settings.syncEnabled("sync.content.dreams", true)
        LifelogFeature.MEMORIES ->
            settings.syncEnabled("sync.content.photos", false) ||
                settings.syncEnabled("sync.content.videos", false) ||
                settings.syncEnabled("sync.content.voice", false)
        LifelogFeature.LEGACY -> false
        LifelogFeature.TASKS -> settings.syncEnabled("sync.content.tasks", false)
        LifelogFeature.FINANCES -> settings.syncEnabled("sync.content.finances", false)
        LifelogFeature.NOTES -> settings.syncEnabled("sync.content.notes", false)
        LifelogFeature.JOURNAL, LifelogFeature.INSIGHTS -> false
    }

private fun SyncArchiveSnapshot.filterBySyncSelection(settings: Map<String, String>): SyncArchiveSnapshot {
    val selectedEntries = if (settings.syncEnabled("sync.content.diary", true)) entries else emptyList()
    val selectedIds = selectedEntries.mapTo(hashSetOf()) { it.id }
    return copy(
        entries = selectedEntries,
        featureRecords = featureRecords.filter { it.isSelectedForSync(settings) },
        attachments = attachments.filter { item ->
            isAttachmentSelectedForSync(
                item.mimeType,
                parentDiaryEntryIncluded = item.diaryEntryId in selectedIds,
                settings = settings
            )
        }
    )
}
