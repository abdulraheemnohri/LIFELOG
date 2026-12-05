package app.lifelog.security

import app.lifelog.DiaryAttachmentItem
import app.lifelog.domain.LifelogFeature
import app.lifelog.security.VaultEncryptedDiaryRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.awt.Image
import java.io.ByteArrayInputStream
import javax.imageio.ImageIO
import javax.swing.ImageIcon
import javax.swing.JLabel
import javax.swing.JOptionPane
import javax.swing.JScrollPane
import org.apache.pdfbox.Loader
import org.apache.pdfbox.rendering.PDFRenderer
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
data class DesktopBookmarkAttachmentStorageReport(
    val attachmentCount: Int,
    val totalBytes: Long,
    val removedMissingMetadata: Int,
    val removedOrphanFiles: Int
)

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
                FileNameExtensionFilter("Images (PNG, JPG, GIF)", "png", "jpg", "jpeg", "gif")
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
        require(existing.size < MAX_PER_BOOKMARK && record.tags.size < 30) { "A bookmark can contain up to 20 files and 30 total tags." }

        val id = UUID.randomUUID().toString()
        val name = file.name.filterNot { it.isISOControl() }.take(240).ifBlank { "Attachment" }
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

    suspend fun deleteAll(
        vault: VaultEncryptedDiaryRepository,
        recordId: String
    ) = withContext(Dispatchers.IO) {
        val record = vault.listFeatureRecords(LifelogFeature.BOOKMARKS).firstOrNull { it.id == recordId }
            ?: return@withContext
        val attachments = record.tags.filter { it.startsWith(TAG_PREFIX) }.mapNotNull(::decodeTag)
        vault.saveFeatureRecord(record.copy(tags = record.tags.filterNot { it.startsWith(TAG_PREFIX) }))
        attachments.forEach { item ->
            val file = fileFor(item.id)
            check(!file.exists() || file.delete()) { "Could not remove encrypted attachment ${item.displayName}." }
        }
    }

    /**
     * Audits the encrypted bookmark-media index against files on disk.
     * Missing-file metadata is removed; orphan ciphertext is deleted only after a 24-hour grace period.
     */
    suspend fun repairStorageAndGetReport(
        vault: VaultEncryptedDiaryRepository
    ): DesktopBookmarkAttachmentStorageReport = withContext(Dispatchers.IO) {
        check(vault.isUnlocked) { "Unlock the LIFELOG vault before managing encrypted attachments." }
        val records = vault.listFeatureRecords(LifelogFeature.BOOKMARKS)
        val knownIds = mutableSetOf<String>()
        var removedMissingMetadata = 0
        var totalBytes = 0L
        var attachmentCount = 0

        records.forEach { record ->
            val attachmentTags = record.tags.filter { it.startsWith(TAG_PREFIX) }
            val validTags = mutableListOf<String>()
            attachmentTags.forEach { tag ->
                val item = decodeTag(tag)
                if (item != null && fileFor(item.id).isFile && knownIds.add(item.id)) {
                    validTags += tag
                    totalBytes += item.sizeBytes.coerceAtLeast(0)
                    attachmentCount++
                } else {
                    removedMissingMetadata++
                }
            }
            if (validTags.size != attachmentTags.size) {
                vault.saveFeatureRecord(record.copy(tags = record.tags.filterNot { it.startsWith(TAG_PREFIX) } + validTags))
            }
        }

        val expectedNames = knownIds.mapTo(hashSetOf()) { fileFor(it).name }
        val cutoff = System.currentTimeMillis() - ORPHAN_GRACE_MILLIS
        var removedOrphanFiles = 0
        directory.listFiles().orEmpty().forEach { file ->
            val managed = file.name.endsWith(".lifemedia") || (file.name.startsWith(".") && file.name.endsWith(".tmp"))
            if (managed && file.isFile && file.lastModified() <= cutoff &&
                (file.name.endsWith(".tmp") || file.name !in expectedNames) && file.delete()
            ) {
                removedOrphanFiles++
            }
        }

        DesktopBookmarkAttachmentStorageReport(
            attachmentCount = attachmentCount,
            totalBytes = totalBytes,
            removedMissingMetadata = removedMissingMetadata,
            removedOrphanFiles = removedOrphanFiles
        )
    }

    suspend fun open(
        vault: VaultEncryptedDiaryRepository,
        recordId: String,
        attachmentId: String
    ) = withContext(Dispatchers.IO) {
        val item = list(vault, recordId).firstOrNull { it.id == attachmentId }
            ?: throw IllegalArgumentException("Attachment was not found.")
        val encryptedFile = fileFor(attachmentId)
        require(encryptedFile.isFile && encryptedFile.length() in 1..(MAX_BYTES + 128).toLong()) {
            "Encrypted attachment is missing or exceeds the 25 MiB limit."
        }
        val encrypted = encryptedFile.readBytes()
        val plaintext = try {
            vault.decryptAttachment(attachmentId, encrypted)
        } finally {
            encrypted.fill(0)
        }
        try {
            if (item.mimeType == "application/pdf") {
                Loader.loadPDF(plaintext).use { document ->
                    require(document.numberOfPages > 0) { "The PDF contains no pages." }
                    val page = document.getPage(0).mediaBox
                    require(page.width <= 2500f && page.height <= 2500f) { "The first PDF page is too large to preview safely." }
                    val rendered = PDFRenderer(document).renderImageWithDPI(0, 72f)
                    val preview = JLabel(ImageIcon(scalePreview(rendered)))
                    val scroll = JScrollPane(preview).apply {
                        preferredSize = java.awt.Dimension(1000, 760)
                    }
                    JOptionPane.showMessageDialog(
                        null,
                        scroll,
                        "${item.displayName} · Page 1 of ${document.numberOfPages}",
                        JOptionPane.INFORMATION_MESSAGE
                    )
                }
            } else {
                val image = decodeSafePreviewImage(plaintext)
                JOptionPane.showMessageDialog(
                    null,
                    JScrollPane(JLabel(ImageIcon(scalePreview(image)))).apply {
                        preferredSize = java.awt.Dimension(1000, 760)
                    },
                    item.displayName,
                    JOptionPane.INFORMATION_MESSAGE
                )
            }
        } finally {
            plaintext.fill(0)
        }
    }

    /**
     * Reads image dimensions before decoding pixels to avoid decompression-bomb allocations.
     * Only bounded single-frame previews are decoded; the original encrypted file is unchanged.
     */
    private fun decodeSafePreviewImage(bytes: ByteArray): Image {
        val input = ImageIO.createImageInputStream(ByteArrayInputStream(bytes))
            ?: throw IllegalArgumentException("This image format cannot be previewed on this computer.")
        input.use { stream ->
            val reader = ImageIO.getImageReaders(stream).asSequence().firstOrNull()
                ?: throw IllegalArgumentException("This image format cannot be previewed on this computer.")
            try {
                reader.input = stream
                val width = reader.getWidth(0)
                val height = reader.getHeight(0)
                require(width in 1..MAX_PREVIEW_DIMENSION && height in 1..MAX_PREVIEW_DIMENSION) {
                    "Image dimensions exceed the safe preview limit."
                }
                require(width.toLong() * height.toLong() <= MAX_PREVIEW_PIXELS) {
                    "Image contains too many pixels for a safe preview."
                }
                return reader.read(0)
                    ?: throw IllegalArgumentException("Could not decode the selected image.")
            } finally {
                reader.dispose()
            }
        }
    }

    private fun scalePreview(image: Image): Image {
        val factor = minOf(1.0, 1100.0 / image.getWidth(null), 850.0 / image.getHeight(null))
        if (factor >= 1.0) return image
        return image.getScaledInstance(
            (image.getWidth(null) * factor).toInt().coerceAtLeast(1),
            (image.getHeight(null) * factor).toInt().coerceAtLeast(1),
            Image.SCALE_SMOOTH
        )
    }

    private fun fileFor(id: String): File {
        require(id.isNotBlank() && id.length <= 200)
        val digest = MessageDigest.getInstance("SHA-256").digest(id.encodeToByteArray())
        val digits = "0123456789abcdef"
        val name = buildString(digest.size * 2) {
            digest.forEach { byte ->
                val value = byte.toInt() and 0xff
                append(digits[value ushr 4])
                append(digits[value and 15])
            }
        }
        digest.fill(0)
        return File(directory, "$name.lifemedia")
    }

    private fun detectMime(file: File): String {
        val header = file.inputStream().use { it.readNBytes(8) }
        return try {
            when {
                header.size >= 5 && header.copyOfRange(0, 5).decodeToString() == "%PDF-" -> "application/pdf"
                header.size == 8 && header.contentEquals(byteArrayOf(
                    0x89.toByte(), 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a
                )) -> "image/png"
                header.size >= 3 && header[0] == 0xff.toByte() &&
                    header[1] == 0xd8.toByte() && header[2] == 0xff.toByte() -> "image/jpeg"
                header.size >= 6 && (header.copyOfRange(0, 6).decodeToString() == "GIF87a" ||
                    header.copyOfRange(0, 6).decodeToString() == "GIF89a") -> "image/gif"
                else -> throw IllegalArgumentException("File contents do not match a supported PDF or image format.")
            }
        } finally {
            header.fill(0)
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
        const val ORPHAN_GRACE_MILLIS = 24L * 60 * 60 * 1000
        const val MAX_PREVIEW_DIMENSION = 12_000
        const val MAX_PREVIEW_PIXELS = 40_000_000L
    }
}
