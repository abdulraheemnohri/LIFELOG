package app.lifelog.domain

/**
 * Structured page metadata is stored inside the encrypted FeatureRecord body.
 * Folder and favorite state remain indexed tags for fast workspace filtering.
 */
data class BookmarkMetadata(
    val url: String,
    val folder: String = "Unsorted",
    val favorite: Boolean = false,
    val pageTitle: String = "",
    val description: String = "",
    val imageUrl: String = "",
    val siteName: String = "",
    val archivedHtml: String = "",
    val highlights: String = ""
)

object BookmarkCodec {
    private const val MARKER = "[[LIFELOG_BOOKMARK_V2]]"
    private const val LEGACY_MARKER = "[[LIFELOG_BOOKMARK_V1]]"
    private const val FOLDER_PREFIX = "bookmark-folder:"
    private const val FAVORITE_TAG = "bookmark-favorite"
    private const val NOTES_MARKER = "--LIFELOG-BOOKMARK-NOTES--"
    private const val ARCHIVE_MARKER = "--LIFELOG-BOOKMARK-ARCHIVE--"

    fun isValidUrl(value: String): Boolean {
        val url = value.trim()
        if (url.length !in 9..2048 || url.any { it.isWhitespace() || it.isISOControl() }) return false
        if (!(url.startsWith("https://", true) || url.startsWith("http://", true))) return false
        if ('\\' in url) return false
        val authority = url.substringAfter("://").substringBefore('/').substringBefore('?').substringBefore('#')
        if (authority.isBlank() || '@' in authority) return false

        val host: String
        val portText: String?
        if (authority.startsWith("[")) {
            val closingBracket = authority.indexOf(']')
            if (closingBracket <= 1) return false
            host = authority.substring(1, closingBracket)
            val suffix = authority.substring(closingBracket + 1)
            if (suffix.isNotEmpty() && !suffix.startsWith(":")) return false
            portText = suffix.removePrefix(":").takeIf { it.isNotEmpty() }
            if (!host.contains(':') || !host.all { it.isDigit() || it.lowercaseChar() in 'a'..'f' || it == ':' || it == '.' }) return false
        } else {
            val colon = authority.lastIndexOf(':')
            if (colon >= 0) {
                if (authority.indexOf(':') != colon) return false
                host = authority.substring(0, colon)
                portText = authority.substring(colon + 1)
            } else {
                host = authority
                portText = null
            }
            if (host.isBlank() || host.length > 253 || host.startsWith('.') || host.endsWith('.')) return false
            if (!host.equals("localhost", true) && !host.split('.').all { label ->
                    label.isNotEmpty() && label.length <= 63 &&
                        label.first().isLetterOrDigit() && label.last().isLetterOrDigit() &&
                        label.all { it.isLetterOrDigit() || it == '-' }
                }) return false
            if (!host.equals("localhost", true) && !host.contains('.')) return false
        }
        if (portText != null && (portText.isEmpty() || portText.toIntOrNull()?.let { it in 1..65535 } != true)) return false
        return true
    }

    fun read(record: FeatureRecord): BookmarkMetadata? {
        if (record.feature != LifelogFeature.BOOKMARKS) return null
        val isV2 = record.body.startsWith(MARKER)
        val marker = if (isV2) MARKER else LEGACY_MARKER
        if (!record.body.startsWith(marker)) return null
        val lines = record.body.substringAfter(marker).trimStart('\n').split('\n')
        val url = lines.firstOrNull().orEmpty()
        if (!isValidUrl(url)) return null
        val folder = record.tags.firstOrNull { it.startsWith(FOLDER_PREFIX) }
            ?.removePrefix(FOLDER_PREFIX)?.takeIf { it.isNotBlank() } ?: "Unsorted"
        if (!isV2) {
            return BookmarkMetadata(url, folder, FAVORITE_TAG in record.tags)
        }
        val metadata = lines.drop(1).takeWhile { it != NOTES_MARKER }.associate { line ->
            val key = line.substringBefore('=', "")
            val value = line.substringAfter('=', "")
            key to decodeHex(value)
        }
        return BookmarkMetadata(
            url = url,
            folder = folder,
            favorite = FAVORITE_TAG in record.tags,
            pageTitle = metadata["title"].orEmpty(),
            description = metadata["description"].orEmpty(),
            imageUrl = metadata["image"].orEmpty().takeIf { isValidUrl(it) }.orEmpty(),
            siteName = metadata["site"].orEmpty(),
            archivedHtml = archiveHtml(record),
            highlights = metadata["highlight"].orEmpty()
        )
    }

    fun write(record: FeatureRecord, metadata: BookmarkMetadata, notes: String = ""): FeatureRecord {
        require(record.feature == LifelogFeature.BOOKMARKS) { "Bookmark metadata belongs to bookmark records." }
        val url = metadata.url.trim()
        require(isValidUrl(url)) { "Enter a valid HTTP or HTTPS URL." }
        val folder = metadata.folder.trim().ifBlank { "Unsorted" }
        require(folder.length <= 60 && folder.none { it.isISOControl() || it == ',' }) { "Folder names must be 60 characters or fewer and cannot contain commas." }
        require(metadata.pageTitle.length <= 300 && metadata.description.length <= 2_000 &&
            metadata.siteName.length <= 120 && metadata.imageUrl.length <= 2_048 && metadata.archivedHtml.length <= 1_000_000 && metadata.highlights.length <= 20_000) {
            "Page metadata exceeds the allowed size."
        }
        require(metadata.imageUrl.isBlank() || isValidUrl(metadata.imageUrl)) { "Preview image must use an HTTP or HTTPS URL." }
        val body = buildString {
            append(MARKER).append('\n')
            append(url).append('\n')
            append("title=").append(encodeHex(metadata.pageTitle)).append('\n')
            append("description=").append(encodeHex(metadata.description)).append('\n')
            append("image=").append(encodeHex(metadata.imageUrl)).append('\n')
            append("site=").append(encodeHex(metadata.siteName)).append('\n')
            append("highlight=").append(encodeHex(metadata.highlights)).append('\n')
            append(NOTES_MARKER)
            if (notes.isNotBlank()) append('\n').append(notes.trim())
            append('\n').append(ARCHIVE_MARKER)
            if (metadata.archivedHtml.isNotBlank()) append('\n').append(encodeHex(metadata.archivedHtml))
        }
        val tags = record.tags.filterNot { it.startsWith(FOLDER_PREFIX) || it == FAVORITE_TAG }.toMutableList()
        tags += "$FOLDER_PREFIX$folder"
        if (metadata.favorite) tags += FAVORITE_TAG
        return record.copy(body = body, tags = tags.distinct().take(30))
    }

    fun notes(record: FeatureRecord): String {
        if (record.feature != LifelogFeature.BOOKMARKS) return record.body
        if (record.body.startsWith(MARKER)) {
            return record.body.substringAfter("$NOTES_MARKER\n", "").substringBefore(ARCHIVE_MARKER).trim().orEmpty()
        }
        return record.body.substringAfter(LEGACY_MARKER, "").lineSequence().drop(1).joinToString("\n").trim()
    }

    fun archiveHtml(record: FeatureRecord): String =
        if (record.feature != LifelogFeature.BOOKMARKS || ARCHIVE_MARKER !in record.body) ""
        else decodeHex(record.body.substringAfter("$ARCHIVE_MARKER\n", ""), 2_000_000).take(1_000_000)

    private fun encodeHex(value: String): String = value.encodeToByteArray().joinToString("") { byte ->
        (byte.toInt() and 0xff).toString(16).padStart(2, '0')
    }

    private fun decodeHex(value: String, maxHexLength: Int = 12_000): String {
        if (value.isEmpty() || value.length % 2 != 0 || value.length > maxHexLength) return ""
        val bytes = ByteArray(value.length / 2)
        for (index in bytes.indices) {
            val byte = value.substring(index * 2, index * 2 + 2).toIntOrNull(16) ?: return ""
            bytes[index] = byte.toByte()
        }
        return bytes.decodeToString(throwOnInvalidSequence = false)
    }
}
