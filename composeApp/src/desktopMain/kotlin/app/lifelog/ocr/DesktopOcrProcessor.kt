package app.lifelog.ocr

import org.apache.pdfbox.Loader
import org.apache.pdfbox.rendering.ImageType
import org.apache.pdfbox.rendering.PDFRenderer
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration
import java.util.Base64
import javax.imageio.ImageIO

/**
 * Optional desktop OCR adapter. It only permits Ollama on the same computer;
 * images are never sent to a LAN host or a cloud endpoint.
 */
internal object DesktopOcrProcessor {
    const val DEFAULT_MODEL = "longwayxu/xiaomi-ocr-0:bf16"
    private const val MAX_IMAGE_BYTES = 10 * 1024 * 1024
    private const val MAX_PDF_BYTES = 25 * 1024 * 1024
    private const val MAX_RESPONSE_BYTES = 2 * 1024 * 1024
    private const val MAX_DOCUMENT_TEXT_BYTES = 8 * 1024 * 1024
    private const val MAX_PDF_PAGES = 20
    private const val MAX_PAGE_DIMENSION_POINTS = 2_000f
    private const val PDF_RENDER_DPI = 120f
    private const val DEFAULT_ENDPOINT = "http://127.0.0.1:11434"
    private const val PROMPT = "Read this image as a document. Extract all visible text faithfully. Preserve line breaks, headings, table rows and key-value pairs where possible. Do not summarize or invent missing text. Return only the extracted content."

    private val httpClient: HttpClient = HttpClient.newBuilder()
        .connectTimeout(Duration.ofSeconds(4))
        .followRedirects(HttpClient.Redirect.NEVER)
        .build()


    /** Downloads the optional model into the user's local Ollama model store. */
    fun downloadModel(onProgress: (String) -> Unit = {}) {
        val process = try {
            ProcessBuilder("ollama", "pull", DEFAULT_MODEL)
                .redirectErrorStream(true)
                .start()
        } catch (error: Exception) {
            throw IllegalStateException("Ollama CLI was not found. Install Ollama for Windows, then retry.", error)
        }
        process.inputStream.bufferedReader().useLines { lines ->
            lines.forEach { line -> onProgress(line.take(500)) }
        }
        val exit = process.waitFor()
        require(exit == 0) { "Ollama model download failed (exit code $exit). Check network access and free disk space." }
    }

    fun recognize(file: File, endpoint: String = DEFAULT_ENDPOINT, model: String = DEFAULT_MODEL): String {
        require(file.isFile && file.canRead()) { "Selected document cannot be read." }
        val extension = file.extension.lowercase()
        require(isSupportedDocumentExtension(extension)) {
            "Choose a PNG, JPG, JPEG, WEBP or PDF document."
        }
        require(model.matches(Regex("[A-Za-z0-9._:/-]{1,160}"))) { "Invalid local model name." }
        val base = validateLoopbackEndpoint(endpoint)
        return if (extension == "pdf") recognizePdf(file, base, model) else {
            require(file.length() in 1..MAX_IMAGE_BYTES.toLong()) { "Image must be between 1 byte and 10 MiB." }
            val bytes = file.readBytes()
            try {
                recognizeImage(bytes, base, model)
            } finally {
                bytes.fill(0)
            }
        }
    }

    private fun recognizePdf(file: File, endpoint: URI, model: String): String {
        require(file.length() in 1..MAX_PDF_BYTES.toLong()) { "PDF must be between 1 byte and 25 MiB." }
        val output = StringBuilder()
        Loader.loadPDF(file).use { document ->
            validatePdfPageCount(document.numberOfPages)
            val renderer = PDFRenderer(document)
            for (pageIndex in 0 until document.numberOfPages) {
                val page = document.getPage(pageIndex)
                val mediaBox = page.mediaBox
                validatePdfPageDimensions(mediaBox.width, mediaBox.height)
                val rendered = renderer.renderImageWithDPI(pageIndex, PDF_RENDER_DPI, ImageType.RGB)
                val imageBytes = ByteArrayOutputStream().use { imageOutput ->
                    require(ImageIO.write(rendered, "png", imageOutput)) { "Could not render PDF page ${pageIndex + 1}." }
                    imageOutput.toByteArray()
                }
                rendered.flush()
                require(imageBytes.size in 1..MAX_IMAGE_BYTES) {
                    "Rendered PDF page ${pageIndex + 1} exceeds the 10 MiB image limit."
                }
                val pageText = try {
                    recognizeImage(imageBytes, endpoint, model)
                } finally {
                    imageBytes.fill(0)
                }
                val addition = "\n\n## Page ${pageIndex + 1}\n\n$pageText"
                require(output.toString().encodeToByteArray().size + addition.encodeToByteArray().size <= MAX_DOCUMENT_TEXT_BYTES) {
                    "Combined PDF OCR text exceeded the 8 MiB safety limit."
                }
                output.append(addition)
            }
        }
        return output.toString().trim()
    }

    private fun recognizeImage(bytes: ByteArray, endpoint: URI, model: String): String {
        require(bytes.size in 1..MAX_IMAGE_BYTES) { "Image must be between 1 byte and 10 MiB." }
        val encoded = Base64.getEncoder().encodeToString(bytes)
        val body = """{"model":"${jsonEscape(model)}","prompt":"${jsonEscape(PROMPT)}","images":["$encoded"],"stream":false}"""
        val request = HttpRequest.newBuilder(endpoint.resolve("/api/generate"))
            .timeout(Duration.ofMinutes(5))
            .header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString(body))
            .build()
        val response = try {
            httpClient.send(request, HttpResponse.BodyHandlers.ofInputStream())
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
        responseBytes.fill(0)
        if (response.statusCode() !in 200..299) {
            val message = runCatching { extractJsonString(json, "error") }.getOrNull()
            throw IllegalStateException(message ?: "Local Ollama returned HTTP ${response.statusCode()}.")
        }
        val text = extractJsonString(json, "response").trim()
        require(text.isNotBlank()) { "The local OCR model returned no readable text." }
        return text
    }

    internal fun isSupportedDocumentExtension(extension: String): Boolean =
        extension.lowercase() in setOf("png", "jpg", "jpeg", "webp", "pdf")

    internal fun validatePdfPageCount(pageCount: Int) {
        require(pageCount in 1..MAX_PDF_PAGES) {
            "PDF must contain between 1 and $MAX_PDF_PAGES pages."
        }
    }

    internal fun validatePdfPageDimensions(widthPoints: Float, heightPoints: Float) {
        require(widthPoints.isFinite() && heightPoints.isFinite() &&
            widthPoints > 0f && heightPoints > 0f &&
            widthPoints <= MAX_PAGE_DIMENSION_POINTS && heightPoints <= MAX_PAGE_DIMENSION_POINTS
        ) { "PDF page dimensions are invalid or exceed the 2,000-point safety limit." }
    }

    internal fun validateLoopbackEndpoint(value: String): URI {
        val uri = URI(value)
        require(uri.scheme == "http" && uri.userInfo == null && uri.query == null && uri.fragment == null) {
            "Only a plain HTTP localhost Ollama endpoint is supported."
        }
        require(uri.host == "127.0.0.1") {
            "For privacy, OCR is restricted to Ollama running on this computer (localhost)."
        }
        require(uri.port == -1 || uri.port in 1..65535) { "Invalid local Ollama port." }
        require(uri.path.isNullOrEmpty() || uri.path == "/") { "Endpoint must be the Ollama server root." }
        return URI("http", null, uri.host, if (uri.port == -1) 80 else uri.port, "/", null, null)
    }

    internal fun extractJsonString(json: String, key: String): String {
        val marker = "\"$key\""
        val keyAt = json.indexOf(marker)
        require(keyAt >= 0) { "Ollama response is missing '$key'." }
        var index = json.indexOf(':', keyAt + marker.length) + 1
        require(index > 0) { "Malformed JSON response." }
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
