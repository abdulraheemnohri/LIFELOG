package app.lifelog.domain

/**
 * Structured bookmark metadata stored inside the encrypted FeatureRecord body/tags.
 * The URL is validated as an absolute HTTP(S) address before it can be persisted or opened.
 */
data class BookmarkMetadata(
    val url: String,
    val folder: String = "Unsorted",
    val favorite: Boolean = false
)

object BookmarkCodec {
    private const val MARKER = "[[LIFELOG_BOOKMARK_V1]]"
    private const val FOLDER_PREFIX = "bookmark-folder:"
    private const val FAVORITE_TAG = "bookmark-favorite"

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
        val block = record.body.substringAfter(MARKER, "")
        if (block.isEmpty()) return null
        val url = block.lineSequence().firstOrNull().orEmpty()
        if (!isValidUrl(url)) return null
        val folder = record.tags.firstOrNull { it.startsWith(FOLDER_PREFIX) }
            ?.removePrefix(FOLDER_PREFIX)?.takeIf { it.isNotBlank() } ?: "Unsorted"
        return BookmarkMetadata(url, folder, FAVORITE_TAG in record.tags)
    }

    fun write(record: FeatureRecord, metadata: BookmarkMetadata, notes: String = ""): FeatureRecord {
        require(record.feature == LifelogFeature.BOOKMARKS) { "Bookmark metadata belongs to bookmark records." }
        val url = metadata.url.trim()
        require(isValidUrl(url)) { "Enter a valid HTTP or HTTPS URL." }
        val folder = metadata.folder.trim().ifBlank { "Unsorted" }
        require(folder.length <= 60 && folder.none { it.isISOControl() }) { "Folder names must be 60 characters or fewer." }
        val body = "$MARKER\n$url\n${notes.trim()}".trimEnd()
        val tags = record.tags.filterNot { it.startsWith(FOLDER_PREFIX) || it == FAVORITE_TAG }.toMutableList()
        tags += "$FOLDER_PREFIX$folder"
        if (metadata.favorite) tags += FAVORITE_TAG
        return record.copy(body = body, tags = tags.distinct().take(30))
    }

    fun notes(record: FeatureRecord): String =
        if (record.feature != LifelogFeature.BOOKMARKS) record.body
        else record.body.substringAfter(MARKER, "").lineSequence().drop(1).joinToString("\n").trim()
}
