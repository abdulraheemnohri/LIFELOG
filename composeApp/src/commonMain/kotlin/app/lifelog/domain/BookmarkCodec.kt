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
        val authority = url.substringAfter("://").substringBefore('/').substringBefore('?').substringBefore('#')
        if (authority.isBlank() || authority.startsWith('.') || authority.endsWith('.')) return false
        if ('@' in authority) return false
        val host = authority.substringBefore(':')
        return host.contains('.') || host.equals("localhost", true) || host.startsWith("[")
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
