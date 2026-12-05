package app.lifelog.domain

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.URI
import java.net.URL
import java.nio.charset.Charset

actual suspend fun fetchBookmarkPageMetadata(url: String): BookmarkPageMetadata = withContext(Dispatchers.IO) {
    require(BookmarkCodec.isValidUrl(url)) { "Enter a valid HTTP or HTTPS URL." }
    require(url.startsWith("https://", true)) { "Page metadata fetching requires HTTPS. You can still save and open an HTTP link." }
    var current = url
    repeat(MAX_REDIRECTS + 1) { redirect ->
        require(current.startsWith("https://", true)) { "Metadata redirects must remain on HTTPS." }
        val uri = URI(current)
        val host = uri.host ?: error("The website address has no valid host.")
        require(isPublicHost(host)) { "For privacy, LIFELOG will not fetch pages from local or private network addresses." }
        val connection = (URL(current).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            instanceFollowRedirects = false
            setRequestProperty("User-Agent", "LIFELOG-BookmarkFetcher/1.0")
            setRequestProperty("Accept", "text/html,application/xhtml+xml;q=0.9")
        }
        try {
            val status = connection.responseCode
            if (status in REDIRECT_CODES) {
                require(redirect < MAX_REDIRECTS) { "The website redirected too many times." }
                val location = connection.getHeaderField("Location") ?: error("The website returned an invalid redirect.")
                current = uri.resolve(location).toString()
                require(BookmarkCodec.isValidUrl(current)) { "The website redirected to an unsupported address." }
            } else {
                require(status in 200..299) { "Website request failed (HTTP $status)." }
                val type = connection.contentType.orEmpty().lowercase()
                require(type.contains("text/html") || type.contains("application/xhtml+xml")) {
                    "This link does not return an HTML page."
                }
                val length = connection.getHeaderFieldLong("Content-Length", -1L)
                require(length <= MAX_RESPONSE_BYTES) { "The web page is larger than the 1 MB metadata limit." }
                val bytes = connection.inputStream.use { input ->
                    val output = java.io.ByteArrayOutputStream()
                    val buffer = ByteArray(8 * 1024)
                    var total = 0
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        total += count
                        require(total <= MAX_RESPONSE_BYTES) { "The web page is larger than the 1 MB metadata limit." }
                        output.write(buffer, 0, count)
                    }
                    output.toByteArray()
                }
                val charset = connection.contentType?.substringAfter("charset=", "")?.trim()?.trim('"', '\'')
                    ?.takeIf { it.matches(Regex("[A-Za-z0-9._-]{1,40}")) } ?: "UTF-8"
                val html = runCatching { bytes.toString(Charset.forName(charset)) }.getOrElse { bytes.decodeToString() }
                val parsed = BookmarkHtmlMetadataParser.parse(html)
                val image = parsed.imageUrl.takeIf { it.isNotBlank() }?.let { raw ->
                    runCatching { uri.resolve(raw).toString() }.getOrDefault("")
                }?.takeIf(BookmarkCodec::isValidUrl).orEmpty()
                return@withContext parsed.copy(imageUrl = image, archivedHtml = html.take(MAX_RESPONSE_BYTES))
            }
        } finally {
            connection.disconnect()
        }
    }
    error("Could not resolve the website metadata.")
}

private fun isPublicHost(host: String): Boolean {
    if (host.equals("localhost", true) || host.endsWith(".localhost", true) || host.endsWith(".local", true)) return false
    val addresses = runCatching { InetAddress.getAllByName(host) }.getOrElse { error("The website host could not be resolved.") }
    return addresses.isNotEmpty() && addresses.all { address ->
        val bytes = address.address.map { it.toInt() and 0xff }
        if (bytes.size == 4) {
            val a = bytes[0]
            val b = bytes[1]
            val c = bytes[2]
            !(a == 0 || a == 10 || a == 127 || (a == 169 && b == 254) ||
                (a == 172 && b in 16..31) || (a == 192 && b == 168) ||
                (a == 100 && b in 64..127) || (a == 192 && b == 0 && c == 0) ||
                (a == 192 && b == 0 && c == 2) || (a == 198 && b in 18..19) ||
                (a == 198 && b == 51 && c == 100) || (a == 203 && b == 0 && c == 113) || a >= 224)
        } else {
            val uniqueLocal = (bytes[0] and 0xfe) == 0xfc
            val linkLocal = bytes[0] == 0xfe && (bytes[1] and 0xc0) == 0x80
            val multicast = bytes[0] == 0xff
            val documentation = bytes[0] == 0x20 && bytes[1] == 0x01 && bytes[2] == 0x0d && bytes[3] == 0xb8
            !address.isAnyLocalAddress && !address.isLoopbackAddress && !address.isLinkLocalAddress &&
                !address.isSiteLocalAddress && !address.isMulticastAddress &&
                !uniqueLocal && !linkLocal && !multicast && !documentation
        }
    }
}

private const val MAX_REDIRECTS = 4
private const val MAX_RESPONSE_BYTES = 1_000_000
private const val CONNECT_TIMEOUT_MS = 5_000
private const val READ_TIMEOUT_MS = 8_000
private val REDIRECT_CODES = setOf(301, 302, 303, 307, 308)
