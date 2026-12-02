package app.lifelog.ocr

import java.io.ByteArrayOutputStream
import java.io.File
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration
import java.util.Base64

/**
 * Optional desktop OCR adapter. It only permits Ollama on the same computer;
 * images are never sent to a LAN host or a cloud endpoint.
 */
internal object DesktopOcrProcessor {
    const val DEFAULT_MODEL = "longwayxu/xiaomi-ocr-0:bf16"
    private const val MAX_IMAGE_BYTES = 10 * 1024 * 1024
    private const val MAX_RESPONSE_BYTES = 2 * 1024 * 1024
    private const val DEFAULT_ENDPOINT = "http://127.0.0.1:11434"

    fun recognize(file: File, endpoint: String = DEFAULT_ENDPOINT, model: String = DEFAULT_MODEL): String {
        require(file.isFile && file.canRead()) { "Selected image cannot be read." }
        require(file.extension.lowercase() in setOf("png", "jpg", "jpeg", "webp")) {
            "Choose a PNG, JPG, JPEG or WEBP image."
        }
        require(file.length() in 1..MAX_IMAGE_BYTES.toLong()) { "Image must be between 1 byte and 10 MiB." }
        require(model.matches(Regex("[A-Za-z0-9._:/-]{1,160}"))) { "Invalid local model name." }
        val base = validateLoopbackEndpoint(endpoint)
        val bytes = file.readBytes()
        require(bytes.size in 1..MAX_IMAGE_BYTES) { "Image must be between 1 byte and 10 MiB." }
        val encoded = Base64.getEncoder().encodeToString(bytes)
        val prompt = "Read this image as a document. Extract all visible text faithfully. Preserve line breaks, headings, table rows and key-value pairs where possible. Do not summarize or invent missing text. Return only the extracted content."
        val body = """{"model":"${jsonEscape(model)}","prompt":"${jsonEscape(prompt)}","images":["$encoded"],"stream":false}"""
        val request = HttpRequest.newBuilder(base.resolve("/api/generate"))
            .timeout(Duration.ofMinutes(5))
            .header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString(body))
            .build()
        val client = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(4))
            .followRedirects(HttpClient.Redirect.NEVER)
            .build()
        val response = try {
            client.send(request, HttpResponse.BodyHandlers.ofInputStream())
        } catch (error: Exception) {
            throw IllegalStateException("Could not reach local Ollama. Start Ollama and confirm the model is installed.", error)
        }
        val responseBytes = response.body().use { input ->
            val output = ByteArrayOutputStream()
            val buffer = ByteArray(8192)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                require(output.size() + count <= MAX_RESPONSE_BYTES) { "Ollama response exceeded the 2 MiB safety limit." }
                output.write(buffer, 0, count)
            }
            output.toByteArray()
        }
        val json = responseBytes.toString(Charsets.UTF_8)
        if (response.statusCode() !in 200..299) {
            val message = runCatching { extractJsonString(json, "error") }.getOrNull()
            throw IllegalStateException(message ?: "Local Ollama returned HTTP ${response.statusCode()}.")
        }
        val text = extractJsonString(json, "response").trim()
        require(text.isNotBlank()) { "The local OCR model returned no readable text." }
        return text
    }

    internal fun validateLoopbackEndpoint(value: String): URI {
        val uri = URI(value)
        require(uri.scheme == "http" && uri.userInfo == null && uri.query == null && uri.fragment == null) {
            "Only a plain HTTP localhost Ollama endpoint is supported."
        }
        require(uri.host == "127.0.0.1" || uri.host == "localhost") {
            "For privacy, OCR is restricted to Ollama running on this computer (localhost)."
        }
        require(uri.port == -1 || uri.port in 1..65535) { "Invalid local Ollama port." }
        require(uri.path.isNullOrEmpty() || uri.path == "/") { "Endpoint must be the Ollama server root." }
        return URI("http", null, uri.host, if (uri.port == -1) 80 else uri.port, "/", null, null)
    }

    internal fun extractJsonString(json: String, key: String): String {
        val marker = "\"${key}\""
        val keyAt = json.indexOf(marker)
        require(keyAt >= 0) { "Ollama response is missing '$key'." }
        var index = json.indexOf(':', keyAt + marker.length) + 1
        require(index > 0) { "Malformed Ollama JSON response." }
        while (index < json.length && json[index].isWhitespace()) index++
        require(index < json.length && json[index] == '"') { "Ollama '$key' field is not text." }
        index++
        val result = StringBuilder()
        while (index < json.length) {
            val char = json[index++]
            when (char) {
                '"' -> return result.toString()
                '\\' -> {
                    require(index < json.length) { "Truncated JSON escape." }
                    when (val escaped = json[index++]) {
                        '"', '\\', '/' -> result.append(escaped)
                        'b' -> result.append('\b')
                        'f' -> result.append('\u000C')
                        'n' -> result.append('\n')
                        'r' -> result.append('\r')
                        't' -> result.append('\t')
                        'u' -> {
                            require(index + 4 <= json.length) { "Truncated Unicode escape." }
                            result.append(json.substring(index, index + 4).toInt(16).toChar())
                            index += 4
                        }
                        else -> throw IllegalArgumentException("Invalid JSON escape.")
                    }
                }
                else -> result.append(char)
            }
        }
        throw IllegalArgumentException("Unterminated JSON string.")
    }

    private fun jsonEscape(value: String): String = buildString {
        value.forEach { char ->
            when (char) {
                '"' -> append("\\\"")
                '\\' -> append("\\\\")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                else -> if (char.code < 0x20) append("\\u%04x".format(char.code)) else append(char)
            }
        }
    }
}
