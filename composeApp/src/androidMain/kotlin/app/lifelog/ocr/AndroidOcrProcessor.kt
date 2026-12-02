package app.lifelog.ocr

import android.content.Context
import android.net.Uri
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions

/**
 * Bundled ML Kit Text Recognition v2 engine.
 *
 * The selected image is processed on-device. No network request or analytics event is made.
 */
object AndroidOcrProcessor {
    fun recognize(context: Context, imageUri: Uri): String {
        val image = InputImage.fromFilePath(context, imageUri)
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        return try {
            Tasks.await(recognizer.process(image)).text.trim()
        } finally {
            recognizer.close()
        }
    }
}
