package app.lifelog.security

import app.lifelog.DiaryAttachmentItem
import app.lifelog.domain.LifelogFeature
import app.lifelog.security.VaultEncryptedDiaryRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.awt.Desktop
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.Base64
import java.util.UUID
import javax.swing.JFileChooser
import javax.swing.filechooser.FileNameExtensionFilter

/**
 * Windows/macOS/Linux bookmark media adapter.
 *
 * Metadata is stored inside the encrypted FeatureRecord tags and media bytes are sealed
 * with the same vault key as diary content. Only opaque file names and ciphertext reach disk.
 */
class DesktopBookmarkAttachmentRepository(
    private val directory: File = File(
        System.getProperty("user.home"),
        ".lifelog/private-media-v1"
    )
) {
    fun chooseFile(mimeType: String): File? {
        require(mimeType == "image/*" || mimeType == "application/pdf")
        val chooser = JFileChooser().apply {
            dialogTitle = if (mimeType == "application/pdf") "Attach a PDF" else "Attach an image"
            isAcceptAllFileFilterUsed = false
            fileFilter = if (mimeType == "application/pdf") {
                FileNameExtensionFilter("PDF documents (*.pdf)", "pdf")
            } else {
                FileNameExtensionFilter("Images (PNG, JPG, GIF, WEBP)", "png", "jpg", "jpeg", "gif", "webp")
            }
        }
        return if (chooser.showOpenDialog(null) == JFileChooser.APPROVE_OPTION) chooser.selectedFile else null
    }

    suspend fun add(
        vault: VaultEncryptedDiaryRepository,
        recordId: String,
        file: File
    ): DiaryAttachmentItem = withContext(Dispatchers.IO) {
        require(file.isFile && file.length() in 1..MAX_BYTES.toLong()) {
            "Choose a file between 1 byte and 25 MiB."
        }
        val mime = detectMime(file)
        require(mime == "application/pdf" || mime.startsWith("image/")) {
            "Only image and PDF attachments are supported in Bookmarks."
        }
        val records = vault.listFeatureRecords(LifelogFeature.BOOKMARKS)
        val record = records.firstOrNull { it.id == recordId }
            ?: throw IllegalArgumentException("Bookmark was not found.")
        val existing = record.tags.filter { it.startsWith(TAG_PREFIX) }
        require(existing.size < MAX_PER_BOOKMARK) { "A bookmark can contain up to 20 files." }

        val id = UUID.randomUUID().toString()
        val name = file.name.take(240).ifBlank { "Attachment" }
        val bytes = file.readBytes()
        val encrypted = try {
            vault.encryptAttachment(id, bytes)
        } finally {
            bytes.fill(0)
        }
        val target = fileFor(id)
        val temporary = File(directory, ".${target.name}.${System.nanoTime()}.tmp")
        try {
            check(directory.exists() || directory.mkdirs()) { "Could not create private attachment storage." }
            Files.write(temporary.toPath(), encrypted)
            Files.move(temporary.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE)
            val item = DiaryAttachmentItem(id, name, mime, file.length())
            val encoded = Base64.getUrlEncoder().withoutPadding().encodeToString(
                listOf(id, name, mime, item.sizeBytes.toString()).joinToString("\n").encodeToByteArray()
            )
            try {
                vault.saveFeatureRecord(record.copy(tags = record.tags + (TAG_PREFIX + encoded)))
            } catch (failure: Throwable) {
                target.delete()
                throw failure
            }
            item
        } finally {
            encrypted.fill(0)
            temporary.delete()
        }
    }

    suspend fun list(
        vault: VaultEncryptedDiaryRepository,
        recordId: String
    ): List<DiaryAttachmentItem> = withContext(Dispatchers.IO) {
        val record = vault.listFeatureRecords(LifelogFeature.BOOKMARKS).firstOrNull { it.id == recordId }
            ?: return@withContext emptyList()
        record.tags.filter { it.startsWith(TAG_PREFIX) }.mapNotNull(::decodeTag)
            .filter { fileFor(it.id).isFile }
    }

    suspend fun delete(
        vault: VaultEncryptedDiaryRepository,
        recordId: String,
        attachmentId: String
    ) = withContext(Dispatchers.IO) {
        val record = vault.listFeatureRecords(LifelogFeature.BOOKMARKS).firstOrNull { it.id == recordId }
            ?: throw IllegalArgumentException("Bookmark was not found.")
        val matching = record.tags.firstOrNull { tag ->
            tag.startsWith(TAG_PREFIX) && decodeTag(tag)?.id == attachmentId
        } ?: throw IllegalArgumentException("Attachment metadata was not found.")
        vault.saveFeatureRecord(record.copy(tags = record.tags - matching))
        val file = fileFor(attachmentId)
        check(!file.exists() || file.delete()) { "Could not remove the encrypted attachment file." }
    }

    suspend fun open(
        vault: VaultEncryptedDiaryRepository,
        recordId: String,
        attachmentId: String
    ) = withContext(Dispatchers.IO) {
        val item = list(vault, recordId).firstOrNull { it.id == attachmentId }
            ?: throw IllegalArgumentException("Attachment was not found.")
        check(Desktop.isDesktopSupported()) { "This computer does not support opening files." }
        val encrypted = fileFor(attachmentId).readBytes()
        val plaintext = try {
            vault.decryptAttachment(attachmentId, encrypted)
        } finally {
            encrypted.fill(0)
        }
        val suffix = when {
            item.mimeType == "application/pdf" -> ".pdf"
            item.mimeType == "image/png" -> ".png"
            item.mimeType == "image/gif" -> ".gif"
            item.mimeType == "image/webp" -> ".webp"
            else -> ".jpg"
        }
        val temporary = Files.createTempFile("lifelog-preview-", suffix).toFile()
        try {
            Files.write(temporary.toPath(), plaintext)
            Desktop.getDesktop().open(temporary)
            temporary.deleteOnExit()
        } finally {
            plaintext.fill(0)
        }
    }

    private fun fileFor(id: String): File {
        require(id.isNotBlank() && id.length <= 200)
        val digest = MessageDigest.getInstance("SHA-256").digest(id.encodeToByteArray())
        val name = digest.joinToString("") { "%02x".format(it) }
        digest.fill(0)
        return File(directory, "$name.lifemedia")
    }

    private fun detectMime(file: File): String {
        val extension = file.extension.lowercase()
        return when (extension) {
            "pdf" -> "application/pdf"
            "png" -> "image/png"
            "jpg", "jpeg" -> "image/jpeg"
            "gif" -> "image/gif"
            "webp" -> "image/webp"
            else -> throw IllegalArgumentException("Unsupported attachment type.")
        }
    }

    private fun decodeTag(tag: String): DiaryAttachmentItem? = runCatching {
        val bytes = Base64.getUrlDecoder().decode(tag.removePrefix(TAG_PREFIX))
        val fields = try { bytes.decodeToString().split("\n") } finally { bytes.fill(0) }
        require(fields.size == 4)
        DiaryAttachmentItem(fields[0], fields[1], fields[2], fields[3].toLong())
    }.getOrNull()

    private companion object {
        const val TAG_PREFIX = "bookmark-attachment-v1:"
        const val MAX_BYTES = 25 * 1024 * 1024
        const val MAX_PER_BOOKMARK = 20
    }
}
