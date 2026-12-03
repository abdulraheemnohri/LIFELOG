package app.lifelog.ocr

import android.content.Context
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * Optional Urdu language data for Tesseract4Android.
 * The model is downloaded only after the user explicitly requests it.
 * The Git blob SHA-1 is checked before the file is made available to OCR.
 */
object AndroidUrduOcrModel {
    private const val MODEL_URL =
        "https://raw.githubusercontent.com/tesseract-ocr/tessdata_fast/main/urd.traineddata"
    private const val EXPECTED_GIT_BLOB_SHA1 = "715a159d4abea25294c82971be28be215b3d1c4a"
    private const val MAX_MODEL_BYTES = 10L * 1024L * 1024L

    fun dataDirectory(context: Context): File =
        File(context.filesDir, "lifelog_ocr").apply { mkdirs() }

    fun modelFile(context: Context): File =
        File(dataDirectory(context), "tessdata/urd.traineddata")

    fun isInstalled(context: Context): Boolean {
        val file = modelFile(context)
        if (!file.isFile || file.length() !in 1..MAX_MODEL_BYTES) return false
        return runCatching { gitBlobSha1(file) == EXPECTED_GIT_BLOB_SHA1 }.getOrDefault(false)
    }

    fun download(context: Context, onProgress: (Int) -> Unit = {}) {
        val destination = modelFile(context)
        if (isInstalled(context)) {
            onProgress(100)
            return
        }
        val directory = destination.parentFile ?: error("OCR model directory is unavailable.")
        check(directory.exists() || directory.mkdirs()) { "Could not create the private OCR model directory." }
        val temporary = File(directory, "urd.traineddata.download")
        val connection = (URL(MODEL_URL).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 30_000
            instanceFollowRedirects = false
            setRequestProperty("User-Agent", "LIFELOG-Android-OCR/1.0")
        }
        try {
            connection.connect()
            require(connection.responseCode == HttpURLConnection.HTTP_OK) {
                "Urdu model download failed (HTTP ${connection.responseCode})."
            }
            val declaredLength = connection.contentLengthLong
            require(declaredLength in 1..MAX_MODEL_BYTES) { "Urdu OCR model has an invalid or excessive size." }
            var received = 0L
            connection.inputStream.use { input ->
                temporary.outputStream().buffered().use { output ->
                    val buffer = ByteArray(32 * 1024)
                    while (true) {
                        check(!Thread.currentThread().isInterrupted) { "Urdu OCR model download was interrupted." }
                        val count = input.read(buffer)
                        if (count < 0) break
                        received += count
                        require(received <= MAX_MODEL_BYTES && received <= declaredLength) {
                            "Urdu OCR model exceeded its expected size."
                        }
                        output.write(buffer, 0, count)
                        onProgress(((received * 100) / declaredLength).toInt().coerceIn(0, 99))
                    }
                    buffer.fill(0)
                }
            }
            require(received == declaredLength) { "Urdu OCR model download was incomplete." }
            require(gitBlobSha1(temporary) == EXPECTED_GIT_BLOB_SHA1) {
                "Urdu OCR model integrity verification failed. The file was rejected."
            }
            if (destination.exists()) check(destination.delete()) { "Could not replace the previous Urdu OCR model." }
            check(temporary.renameTo(destination)) { "Could not install the verified Urdu OCR model." }
            onProgress(100)
        } finally {
            connection.disconnect()
            temporary.delete()
        }
    }

    fun delete(context: Context) {
        val directory = File(dataDirectory(context), "tessdata")
        val model = File(directory, "urd.traineddata")
        val partial = File(directory, "urd.traineddata.download")
        if (model.exists()) check(model.delete()) { "Could not remove the Urdu OCR model." }
        if (partial.exists()) check(partial.delete()) { "Could not remove the partial Urdu OCR download." }
        directory.listFiles()?.takeIf { it.isEmpty() }?.let { directory.delete() }
    }

    private fun gitBlobSha1(file: File): String {
        val digest = MessageDigest.getInstance("SHA-1")
        digest.update("blob ${file.length()}\u0000".toByteArray(Charsets.UTF_8))
        file.inputStream().buffered().use { input ->
            val buffer = ByteArray(32 * 1024)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
            buffer.fill(0)
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
}
