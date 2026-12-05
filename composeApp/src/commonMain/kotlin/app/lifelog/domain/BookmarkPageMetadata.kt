package app.lifelog.domain

data class BookmarkPageMetadata(
    val title: String = "",
    val description: String = "",
    val imageUrl: String = "",
    val siteName: String = "",
    val archivedHtml: String = ""
) {
    val hasUsefulMetadata: Boolean
        get() = title.isNotBlank() || description.isNotBlank() || imageUrl.isNotBlank()
}

/**
 * Fetches metadata directly from the user's device. Implementations must reject private
 * network destinations, bound redirects and response size, and never execute page scripts.
 */
expect suspend fun fetchBookmarkPageMetadata(url: String): BookmarkPageMetadata

object BookmarkHtmlMetadataParser {
    private val metaTag = Regex("<meta\\b[^>]*>", RegexOption.IGNORE_CASE)
    private val attribute = Regex("""([a-zA-Z_:][-a-zA-Z0-9_:.]*)\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s>]+))""")
    private val titleTag = Regex("<title\\b[^>]*>(.*?)</title\\s*>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    private val scriptStyle = Regex("<(script|style)\\b[^>]*>.*?</\\1\\s*>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    private val tags = Regex("<[^>]+>")

    fun readableText(html: String): String {
        val withoutActiveContent = Regex(
            "<(script|style|noscript|svg|iframe|object|form)\\b[^>]*>.*?</\\1\\s*>",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
        ).replace(html.take(MAX_HTML_CHARS), " ")
        val withoutComments = Regex("<!--.*?-->", setOf(RegexOption.DOT_MATCHES_ALL)).replace(withoutActiveContent, " ")
        return decodeEntities(tags.replace(withoutComments, " "))
            .replace(Regex("[\\t\\r\\n ]+"), " ")
            .trim()
            .take(MAX_HTML_CHARS)
    }

    fun parse(html: String): BookmarkPageMetadata {
        val safeHtml = html.take(MAX_HTML_CHARS)
        val values = linkedMapOf<String, String>()
        metaTag.findAll(safeHtml).forEach { match ->
            val attrs = attribute.findAll(match.value).associate { attr ->
                val value = attr.groups[2]?.value ?: attr.groups[3]?.value ?: attr.groups[4]?.value.orEmpty()
                attr.groupValues[1].lowercase() to decodeEntities(value).trim()
            }
            val key = (attrs["property"] ?: attrs["name"] ?: attrs["itemprop"]).orEmpty().lowercase()
            val content = attrs["content"].orEmpty()
            if (key.isNotBlank() && content.isNotBlank() && key !in values) values[key] = content
        }
        val fallbackTitle = titleTag.find(safeHtml)?.groupValues?.getOrNull(1)
            ?.let { decodeEntities(scriptStyle.replace(it, "").let(tags::replace).trim()) }.orEmpty()
        return BookmarkPageMetadata(
            title = (values["og:title"] ?: values["twitter:title"] ?: values["title"] ?: fallbackTitle).take(MAX_TITLE),
            description = (values["og:description"] ?: values["description"] ?: values["twitter:description"]).orEmpty().take(MAX_DESCRIPTION),
            imageUrl = (values["og:image"] ?: values["twitter:image"] ?: values["twitter:image:src"]).orEmpty().take(MAX_URL),
            siteName = values["og:site_name"].orEmpty().take(MAX_SITE_NAME)
        )
    }

    private fun decodeEntities(value: String): String {
        val named = mapOf(
            "&amp;" to "&", "&lt;" to "<", "&gt;" to ">", "&quot;" to "\"",
            "&#39;" to "'", "&apos;" to "'", "&nbsp;" to " "
        )
        var result = value
        named.forEach { (entity, decoded) -> result = result.replace(entity, decoded, ignoreCase = true) }
        result = Regex("&#(\\d{1,7});").replace(result) { match ->
            match.groupValues[1].toIntOrNull()?.let { code -> if (code in 1..0x10FFFF) code.toCharSafe() else "" }.orEmpty()
        }
        result = Regex("&#x([0-9a-fA-F]{1,6});").replace(result) { match ->
            match.groupValues[1].toIntOrNull(16)?.let { code -> if (code in 1..0x10FFFF) code.toCharSafe() else "" }.orEmpty()
        }
        return result
    }

    private fun Int.toCharSafe(): String = if (this <= 0xFFFF) toChar().toString() else {
        val value = this - 0x10000
        charArrayOf((0xD800 + (value shr 10)).toChar(), (0xDC00 + (value and 0x3FF)).toChar()).concatToString()
    }

    private const val MAX_HTML_CHARS = 1_000_000
    private const val MAX_TITLE = 300
    private const val MAX_DESCRIPTION = 2_000
    private const val MAX_URL = 2_048
    private const val MAX_SITE_NAME = 120
}
