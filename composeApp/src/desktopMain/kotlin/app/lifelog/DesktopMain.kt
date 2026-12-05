package app.lifelog

import androidx.compose.runtime.*
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.foundation.focusable
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import app.lifelog.ocr.DesktopOcrProcessor
import app.lifelog.notifications.DesktopHabitReminder
import app.lifelog.notifications.DesktopTaskReminder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import javax.swing.JFileChooser
import javax.swing.JOptionPane
import javax.swing.filechooser.FileNameExtensionFilter

fun main() = application {
    Window(onCloseRequest = ::exitApplication, title = "LIFELOG — Private Journal") {
        var ocrText by remember { mutableStateOf<String?>(null) }
        var ocrStatus by remember { mutableStateOf("") }
        var ocrBusy by remember { mutableStateOf(false) }
        var modelDownloadBusy by remember { mutableStateOf(false) }
        var interactionSignal by remember { mutableStateOf(0) }
        val scope = rememberCoroutineScope()

        DisposableEffect(Unit) {
            DesktopHabitReminder.restoreAll()
            DesktopTaskReminder.restoreAll()
            onDispose {
                DesktopHabitReminder.shutdown()
                DesktopTaskReminder.shutdown()
            }
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) {
                            awaitPointerEvent()
                            interactionSignal++
                        }
                    }
                }
                .onPreviewKeyEvent {
                    interactionSignal++
                    false
                }
                .focusable()
        ) {
        LifelogApp(
            interactionSignal = interactionSignal,
            onSyncHabitReminder = { record, removedId -> DesktopHabitReminder.sync(record, removedId) },
            onSyncTaskReminder = { record, removedId -> DesktopTaskReminder.sync(record, removedId) },
            ocrText = ocrText,
            ocrStatus = ocrStatus,
            ocrBusy = ocrBusy,
            ocrAvailable = true,
            onStartOcr = {
                if (!ocrBusy) {
                    val chooser = JFileChooser().apply {
                        dialogTitle = "Choose an image or PDF for local OCR"
                        isAcceptAllFileFilterUsed = false
                        fileFilter = FileNameExtensionFilter("Documents (PNG, JPG, JPEG, WEBP, PDF)", "png", "jpg", "jpeg", "webp", "pdf")
                    }
                    if (chooser.showOpenDialog(null) == JFileChooser.APPROVE_OPTION) {
                        val selected = chooser.selectedFile
                        val consent = JOptionPane.showConfirmDialog(
                            null,
                            "Send this selected image or PDF pages only to Ollama at 127.0.0.1:11434 on this computer for Xiaomi-OCR-0 processing? The image will not be sent to a LAN or cloud service.",
                            "Confirm local OCR",
                            JOptionPane.YES_NO_OPTION,
                            JOptionPane.QUESTION_MESSAGE
                        )
                        if (consent == JOptionPane.YES_OPTION) {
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
                }
            },
            onDownloadOcrModel = {
                if (!modelDownloadBusy) {
                    modelDownloadBusy = true
                    JOptionPane.showMessageDialog(null, "Downloading Xiaomi-OCR-0 into the local Ollama model store. This is approximately 1.8 GB and requires network access.", "LIFELOG OCR model", JOptionPane.INFORMATION_MESSAGE)
                    scope.launch {
                        try {
                            withContext(Dispatchers.IO) {
                                DesktopOcrProcessor.downloadModel { line -> println("[LIFELOG OCR] $line") }
                            }
                            JOptionPane.showMessageDialog(null, "Xiaomi-OCR-0 is downloaded locally and ready for OCR.", "LIFELOG OCR model", JOptionPane.INFORMATION_MESSAGE)
                        } catch (error: Exception) {
                            JOptionPane.showMessageDialog(null, "Model download failed: ${error.message ?: "unknown error"}", "LIFELOG OCR model", JOptionPane.ERROR_MESSAGE)
                        } finally {
                            modelDownloadBusy = false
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
}
