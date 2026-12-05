package app.lifelog.security

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.Base64
import java.util.UUID
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import app.lifelog.DiaryAttachmentItem

/**
 * Windows/JVM attachment store. Payload and user-facing metadata are encrypted with
 * the unlocked LIFELOG vault; filenames are SHA-256 identifiers and never user names.
 * External preview is deliberately handled by the UI with explicit consent.
 */
object DesktopAttachmentRepository {
    private const val SETTINGS_PREFIX = "lifelog.desktop.attachment.v1."
    private const val MAX_BYTES = 25 * 1024 * 1024
    private val directory = File(System.getProperty("user.home"), ".lifelog/attachments-v1")
    private val lock = Any()

    suspend fun add(
        vault: VaultEncryptedDiaryRepository,
        entryId: String,
        displayName: String,
        mimeType: String,
        plaintext: ByteArray
    ): DiaryAttachmentItem {
        require(entryId.isNotBlank() && entryId.length <= 200)
        require(displayName.isNotBlank() && displayName.length <= 240)
        require(mimeType.isNotBlank() && mimeType.length <= 160)
        require(plaintext.isNotEmpty() && plaintext.size <= MAX_BYTES) { "Attachment must be between 1 byte and 25 MiB." }
        check(vault.isUnlocked) { "Unlock the vault before adding attachments." }
        val id = UUID.randomUUID().toString()
        val now = System.currentTimeMillis()
        val metadataBytes = encodeMetadata(entryId, displayName.take(240), mimeType.take(160), plaintext.size.toLong(), now)
        val metadataCiphertext = try {
            vault.encryptAttachment("desktop-metadata:$id", metadataBytes)
        } finally {
            metadataBytes.fill(0)
        }
        val encryptedPayload = vault.encryptAttachment(id, plaintext)
        try {
            synchronized(lock) {
                check(directory.exists() || directory.mkdirs()) { "Could not create private attachment directory." }
                val target = fileFor(id)
                val temporary = File(directory, ".${target.name}.${System.nanoTime()}.tmp")
                try {
                    FileOutputStream(temporary).use { stream ->
                        stream.write(encryptedPayload)
                        stream.flush()
                        stream.fd.sync()
                    }
                    try {
                        Files.move(temporary.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE)
                    } catch (_: java.nio.file.AtomicMoveNotSupportedException) {
                        // The temporary file is already encrypted and in the same private directory.
                        Files.move(temporary.toPath(), target.toPath())
                    }
                } finally {
                    if (temporary.exists()) temporary.delete()
                }
            }
            val encoded = Base64.getEncoder().encodeToString(metadataCiphertext)
            try {
                vault.writeSetting(SETTINGS_PREFIX + id, encoded)
            } catch (error: Throwable) {
                fileFor(id).delete()
                throw error
            }
        } finally {
            metadataCiphertext.fill(0)
            encryptedPayload.fill(0)
        }
        return DiaryAttachmentItem(id, displayName.take(240), mimeType.take(160), plaintext.size.toLong())
    }

    suspend fun list(vault: VaultEncryptedDiaryRepository, entryId: String): List<DiaryAttachmentItem> {
        check(vault.isUnlocked) { "Unlock the vault before viewing attachments." }
        val settings = vault.readSettings()
        return settings.entries.asSequence()
            .filter { it.key.startsWith(SETTINGS_PREFIX) && it.value.isNotBlank() }
            .mapNotNull { (key, value) ->
                val id = key.removePrefix(SETTINGS_PREFIX)
                decodeMetadata(vault, id, value)
            }
            .filter { it.entryId == entryId && fileFor(it.id).isFile }
            .map { DiaryAttachmentItem(it.id, it.displayName, it.mimeType, it.sizeBytes) }
            .sortedBy { it.displayName.lowercase() }
            .toList()
    }

    suspend fun read(vault: VaultEncryptedDiaryRepository, entryId: String, attachmentId: String): ByteArray {
        check(vault.isUnlocked) { "Unlock the vault before opening attachments." }
        val settings = vault.readSettings()
        val encoded = settings[SETTINGS_PREFIX + attachmentId]
            ?: throw IllegalStateException("Attachment metadata was not found.")
        val metadata = decodeMetadata(vault, attachmentId, encoded)
            ?: throw IllegalStateException("Attachment metadata is invalid.")
        require(metadata.entryId == entryId) { "Attachment does not belong to this diary entry." }
        val file = fileFor(attachmentId)
        check(file.isFile && file.length() in 1..(MAX_BYTES + 128).toLong()) { "Encrypted attachment file is missing or invalid." }
        val ciphertext = file.readBytes()
        try {
            return vault.decryptAttachment(attachmentId, ciphertext).also { bytes ->
                if (bytes.size.toLong() != metadata.sizeBytes) {
                    bytes.fill(0)
                    throw IllegalStateException("Attachment size does not match encrypted metadata.")
                }
            }
        } finally {
            ciphertext.fill(0)
        }
    }

    suspend fun delete(vault: VaultEncryptedDiaryRepository, entryId: String, attachmentId: String) {
        check(vault.isUnlocked) { "Unlock the vault before deleting attachments." }
        val settings = vault.readSettings()
        val encoded = settings[SETTINGS_PREFIX + attachmentId] ?: return
        val metadata = decodeMetadata(vault, attachmentId, encoded)
            ?: throw IllegalStateException("Attachment metadata is invalid.")
        require(metadata.entryId == entryId) { "Attachment does not belong to this diary entry." }
        check(!fileFor(attachmentId).exists() || fileFor(attachmentId).delete()) { "Could not delete encrypted attachment." }
        vault.writeSetting(SETTINGS_PREFIX + attachmentId, "")
    }

    suspend fun deleteAll(vault: VaultEncryptedDiaryRepository, entryId: String) {
        list(vault, entryId).forEach { delete(vault, entryId, it.id) }
    }

    suspend fun storageReport(vault: VaultEncryptedDiaryRepository): String {
        check(vault.isUnlocked) { "Unlock the vault before managing attachment storage." }
        val items = vault.readSettings().entries.filter { it.key.startsWith(SETTINGS_PREFIX) && it.value.isNotBlank() }
            .mapNotNull { (key, value) -> decodeMetadata(vault, key.removePrefix(SETTINGS_PREFIX), value) }
        val bytes = items.sumOf { it.sizeBytes }
        val knownNames = items.mapTo(hashSetOf()) { fileFor(it.id).name }
        val cutoff = System.currentTimeMillis() - 24L * 60 * 60 * 1000
        var cleaned = 0
        synchronized(lock) {
            directory.listFiles().orEmpty().forEach { file ->
                val staleTemp = file.name.startsWith(".") && file.name.endsWith(".tmp")
                val orphanCiphertext = file.name.endsWith(".lifemedia") && file.name !in knownNames
                if ((staleTemp || orphanCiphertext) && file.isFile && file.lastModified() <= cutoff && file.delete()) cleaned++
            }
        }
        return "Encrypted desktop attachments: ${items.size} · ${bytes / 1024} KB. Removed ${cleaned} stale encrypted/temp file(s). Files are stored in the user profile's .lifelog/attachments-v1 folder."
    }

    private fun decodeMetadata(vault: VaultEncryptedDiaryRepository, id: String, encoded: String): Metadata? {
        val ciphertext = runCatching { Base64.getDecoder().decode(encoded) }.getOrNull() ?: return null
        val plaintext = try {
            vault.decryptAttachment("desktop-metadata:$id", ciphertext)
        } catch (_: Exception) {
            return null
        } finally {
            ciphertext.fill(0)
        }
        return try {
            DataInputStream(ByteArrayInputStream(plaintext)).use { input ->
                if (input.readInt() != 1) return null
                val entryId = input.readUTF()
                val displayName = input.readUTF()
                val mimeType = input.readUTF()
                val size = input.readLong()
                val created = input.readLong()
                if (input.available() != 0 || entryId.isBlank() || size !in 1..MAX_BYTES.toLong()) return null
                Metadata(id, entryId, displayName, mimeType, size, created)
            }
        } catch (_: Exception) {
            null
        } finally {
            plaintext.fill(0)
        }
    }

    private fun encodeMetadata(entryId: String, displayName: String, mimeType: String, size: Long, created: Long): ByteArray =
        ByteArrayOutputStream().also { bytes ->
            DataOutputStream(bytes).use { out ->
                out.writeInt(1)
                out.writeUTF(entryId)
                out.writeUTF(displayName)
                out.writeUTF(mimeType)
                out.writeLong(size)
                out.writeLong(created)
            }
        }.toByteArray()

    private fun fileFor(id: String): File {
        val digest = MessageDigest.getInstance("SHA-256").digest(id.encodeToByteArray())
        val name = digest.joinToString("") { "%02x".format(it.toInt() and 0xff) }
        digest.fill(0)
        return File(directory, "$name.lifemedia")
    }

    private data class Metadata(
        val id: String,
        val entryId: String,
        val displayName: String,
        val mimeType: String,
        val sizeBytes: Long,
        val createdAt: Long
    )
}
