package app.lifelog.ocr

import android.content.Context
import android.net.Uri
import android.graphics.BitmapFactory
import com.googlecode.tesseract.android.TessBaseAPI
import java.io.File
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions
import com.google.mlkit.vision.text.devanagari.DevanagariTextRecognizerOptions
import com.google.mlkit.vision.text.japanese.JapaneseTextRecognizerOptions
import com.google.mlkit.vision.text.korean.KoreanTextRecognizerOptions

/**
 * Bundled ML Kit Text Recognition v2 engines.
 *
 * The selected image is processed on-device. No network request or analytics event is made.
 * Urdu is handled by a separate optional Tesseract model; other Arabic-script languages are not exposed here.
 */
object AndroidOcrProcessor {
    const val LATIN = "LATIN"
    const val DEVANAGARI = "DEVANAGARI"
    const val CHINESE = "CHINESE"
    const val JAPANESE = "JAPANESE"
    const val KOREAN = "KOREAN"
    const val URDU = "URDU"

    val supportedScripts = setOf(LATIN, DEVANAGARI, CHINESE, JAPANESE, KOREAN, URDU)

    fun recognize(context: Context, imageUri: Uri, script: String = LATIN): String {
        require(script in supportedScripts) { "Choose a supported OCR script." }
        if (script == URDU) return recognizeUrdu(context, imageUri)
        val image = InputImage.fromFilePath(context, imageUri)
        val recognizer: TextRecognizer = when (script) {
            LATIN -> TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
            DEVANAGARI -> TextRecognition.getClient(DevanagariTextRecognizerOptions.Builder().build())
            CHINESE -> TextRecognition.getClient(ChineseTextRecognizerOptions.Builder().build())
            JAPANESE -> TextRecognition.getClient(JapaneseTextRecognizerOptions.Builder().build())
            KOREAN -> TextRecognition.getClient(KoreanTextRecognizerOptions.Builder().build())
            else -> error("Unsupported OCR script.")
        }
        return try {
            Tasks.await(recognizer.process(image)).text.trim()
        } finally {
            recognizer.close()
        }
    }

    private fun recognizeUrdu(context: Context, imageUri: Uri): String {
        require(AndroidUrduOcrModel.isInstalled(context)) {
            "Urdu OCR model is not installed. Download it from Settings -> OCR models first."
        }
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(imageUri)?.use { input ->
            BitmapFactory.decodeStream(input, null, bounds)
        } ?: error("Could not inspect the selected image.")
        require(bounds.outWidth > 0 && bounds.outHeight > 0) { "Selected image dimensions are invalid." }
        var sampleSize = 1
        while (bounds.outWidth / sampleSize > 2_800 ||
            bounds.outHeight / sampleSize > 2_800 ||
            (bounds.outWidth.toLong() / sampleSize) * (bounds.outHeight.toLong() / sampleSize) > 6_000_000L
        ) {
            sampleSize *= 2
        }
        val bitmap = context.contentResolver.openInputStream(imageUri)?.use { input ->
            BitmapFactory.decodeStream(input, null, BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = android.graphics.Bitmap.Config.ARGB_8888
            })
        } ?: error("Could not decode the selected image.")
        val api = TessBaseAPI()
        try {
            val dataPath = AndroidUrduOcrModel.dataDirectory(context).absolutePath + File.separator
            check(api.init(dataPath, "urd", TessBaseAPI.OEM_LSTM_ONLY)) {
                "Could not initialize the Urdu OCR engine."
            }
            api.setPageSegMode(TessBaseAPI.PageSegMode.PSM_AUTO)
            api.setImage(bitmap)
            return api.getUTF8Text()?.trim().orEmpty().also { text ->
                require(text.isNotBlank()) { "No readable Urdu text was found." }
            }
        } finally {
            api.recycle()
            bitmap.recycle()
        }
    }
}
