package app.lifelog.security

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest

/**
 * Private Android file store for vault-encrypted media.
 *
 * Plaintext is encrypted in memory by VaultEncryptedDiaryRepository and is never written
 * to disk by this class. Files use opaque SHA-256 names, live under app-private storage,
 * and are committed by an atomic rename after the ciphertext has been synced.
 *
 * This store intentionally does not expose raw filesystem paths to the UI.
 */
class AndroidEncryptedAttachmentStore(
    context: Context,
    private val vault: VaultEncryptedDiaryRepository
) {
    private val directory = File(context.applicationContext.filesDir, DIRECTORY_NAME)

    suspend fun save(attachmentId: String, plaintext: ByteArray) = withContext(Dispatchers.IO) {
        validateId(attachmentId)
        require(plaintext.isNotEmpty() && plaintext.size <= MAX_PLAINTEXT_BYTES) {
            "Attachment must be between 1 byte and 25 MiB."
        }
        check(directory.exists() || directory.mkdirs()) { "Could not create private attachment storage." }
        val encrypted = vault.encryptAttachment(attachmentId, plaintext)
        val target = fileFor(attachmentId)
        val temporary = File(directory, ".${target.name}.${System.nanoTime()}.tmp")
        try {
            FileOutputStream(temporary).use { output ->
                output.write(encrypted)
                output.flush()
                output.fd.sync()
            }
            if (target.exists() && !target.delete()) {
                throw IllegalStateException("Could not replace the existing encrypted attachment.")
            }
            if (!temporary.renameTo(target)) {
                throw IllegalStateException("Could not commit encrypted attachment to private storage.")
            }
        } finally {
            encrypted.fill(0)
            if (temporary.exists()) temporary.delete()
        }
    }

    suspend fun read(attachmentId: String): ByteArray = withContext(Dispatchers.IO) {
        validateId(attachmentId)
        val file = fileFor(attachmentId)
        check(file.isFile) { "Attachment was not found." }
        require(file.length() in 1..MAX_ENCRYPTED_BYTES.toLong()) { "Encrypted attachment file size is invalid." }
        val encrypted = file.readBytes()
        try {
            vault.decryptAttachment(attachmentId, encrypted)
        } finally {
            encrypted.fill(0)
        }
    }

    suspend fun delete(attachmentId: String): Boolean = withContext(Dispatchers.IO) {
        validateId(attachmentId)
        val file = fileFor(attachmentId)
        !file.exists() || file.delete()
    }

    suspend fun exists(attachmentId: String): Boolean = withContext(Dispatchers.IO) {
        validateId(attachmentId)
        fileFor(attachmentId).isFile
    }

    private fun fileFor(attachmentId: String): File {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(attachmentId.encodeToByteArray())
        val name = buildString(digest.size * 2) {
            digest.forEach { byte ->
                val value = byte.toInt() and 0xff
                append(HEX[value ushr 4])
                append(HEX[value and 15])
            }
        }
        digest.fill(0)
        return File(directory, "$name.lifemedia")
    }

    private fun validateId(attachmentId: String) {
        require(attachmentId.isNotBlank() && attachmentId.length <= 200) {
            "Attachment ID must contain 1–200 characters."
        }
    }

    private companion object {
        const val DIRECTORY_NAME = "lifelog-media-v1"
        const val MAX_PLAINTEXT_BYTES = 25 * 1024 * 1024
        const val MAX_ENCRYPTED_BYTES = MAX_PLAINTEXT_BYTES + 128
        const val HEX = "0123456789abcdef"
    }
}
