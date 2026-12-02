package app.lifelog.ocr

import android.content.Context
import android.net.Uri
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
 * Arabic-script OCR (including Urdu) is not supported by the ML Kit v2 recognizers exposed here.
 */
object AndroidOcrProcessor {
    const val LATIN = "LATIN"
    const val DEVANAGARI = "DEVANAGARI"
    const val CHINESE = "CHINESE"
    const val JAPANESE = "JAPANESE"
    const val KOREAN = "KOREAN"

    val supportedScripts = setOf(LATIN, DEVANAGARI, CHINESE, JAPANESE, KOREAN)

    fun recognize(context: Context, imageUri: Uri, script: String = LATIN): String {
        require(script in supportedScripts) { "Choose a supported OCR script." }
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
}
