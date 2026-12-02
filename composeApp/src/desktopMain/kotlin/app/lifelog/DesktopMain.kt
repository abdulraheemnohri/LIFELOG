package app.lifelog

import androidx.compose.runtime.*
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import app.lifelog.ocr.DesktopOcrProcessor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import javax.swing.JFileChooser
import javax.swing.filechooser.FileNameExtensionFilter

fun main() = application {
    Window(onCloseRequest = ::exitApplication, title = "LIFELOG — Private Journal") {
        var ocrText by remember { mutableStateOf<String?>(null) }
        var ocrStatus by remember { mutableStateOf("") }
        var ocrBusy by remember { mutableStateOf(false) }
        val scope = rememberCoroutineScope()

        LifelogApp(
            ocrText = ocrText,
            ocrStatus = ocrStatus,
            ocrBusy = ocrBusy,
            ocrAvailable = true,
            onStartOcr = {
                if (!ocrBusy) {
                    val chooser = JFileChooser().apply {
                        dialogTitle = "Choose an image for local OCR"
                        isAcceptAllFileFilterUsed = false
                        fileFilter = FileNameExtensionFilter("Images (PNG, JPG, JPEG, WEBP)", "png", "jpg", "jpeg", "webp")
                    }
                    if (chooser.showOpenDialog(null) == JFileChooser.APPROVE_OPTION) {
                        val selected = chooser.selectedFile
                        ocrBusy = true
                        ocrText = null
                        ocrStatus = "Processing with Xiaomi-OCR-0 on this computer…"
                        scope.launch {
                            try {
                                val recognized = withContext(Dispatchers.IO) {
                                    DesktopOcrProcessor.recognize(File(selected.absolutePath))
                                }
                                ocrText = recognized
                                ocrStatus = "OCR complete. Review the extracted text before saving."
                            } catch (error: Exception) {
                                ocrText = null
                                ocrStatus = "OCR failed: ${error.message ?: "unknown local model error"}"
                            } finally {
                                ocrBusy = false
                            }
                        }
                    }
                }
            },
            onClearOcr = {
                ocrText = null
                ocrStatus = ""
                ocrBusy = false
            }
        )
    }
}
