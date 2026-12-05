package app.lifelog

import androidx.compose.runtime.*
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import app.lifelog.ocr.DesktopOcrProcessor
import app.lifelog.security.DesktopBookmarkAttachmentRepository
import app.lifelog.notifications.DesktopHabitReminder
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
        val scope = rememberCoroutineScope()
        val bookmarkAttachments = remember { DesktopBookmarkAttachmentRepository() }

        DisposableEffect(Unit) {
            DesktopHabitReminder.restoreAll()
            onDispose { DesktopHabitReminder.shutdown() }
        }

        LifelogApp(
            onPickAttachment = { vault, recordId, mimeType, onImported ->
                scope.launch {
                    val isBookmark = runCatching {
                        withContext(Dispatchers.IO) {
                            vault.listFeatureRecords(app.lifelog.domain.LifelogFeature.BOOKMARKS).any { it.id == recordId }
                        }
                    }.getOrDefault(false)
                    if (!isBookmark) {
                        JOptionPane.showMessageDialog(null, "Desktop file attachments are currently available in Bookmarks. Journal media import is not enabled on this platform.", "LIFELOG attachment", JOptionPane.INFORMATION_MESSAGE)
                    } else {
                        runCatching { bookmarkAttachments.chooseFile(mimeType) }
                            .onSuccess { selected ->
                                if (selected != null) {
                                    runCatching {
                                        withContext(Dispatchers.IO) { bookmarkAttachments.add(vault, recordId, selected) }
                                    }.onSuccess { onImported() }
                                     .onFailure { error ->
                                         JOptionPane.showMessageDialog(null, error.message ?: "Could not save the encrypted attachment.", "LIFELOG attachment", JOptionPane.ERROR_MESSAGE)
                                     }
                                }
                            }
                            .onFailure { error ->
                                JOptionPane.showMessageDialog(null, error.message ?: "Unsupported attachment type.", "LIFELOG attachment", JOptionPane.ERROR_MESSAGE)
                            }
                    }
                }
            },
            onLoadAttachments = { vault, recordId, onLoaded ->
                scope.launch {
                    val items = runCatching {
                        withContext(Dispatchers.IO) { bookmarkAttachments.list(vault, recordId) }
                    }.getOrDefault(emptyList())
                    onLoaded(items)
                }
            },
            onDeleteAttachments = { vault, recordId, onDeleted ->
                scope.launch {
                    runCatching {
                        withContext(Dispatchers.IO) { bookmarkAttachments.deleteAll(vault, recordId) }
                    }.onSuccess { onDeleted() }
                     .onFailure { error ->
                         JOptionPane.showMessageDialog(null, error.message ?: "Could not remove bookmark files.", "LIFELOG attachment", JOptionPane.ERROR_MESSAGE)
                     }
                }
            },
            onDeleteAttachment = { vault, recordId, attachmentId, onDeleted ->
                scope.launch {
                    runCatching {
                        withContext(Dispatchers.IO) { bookmarkAttachments.delete(vault, recordId, attachmentId) }
                    }.onSuccess { onDeleted() }
                     .onFailure { error ->
                         JOptionPane.showMessageDialog(null, error.message ?: "Could not remove the attachment.", "LIFELOG attachment", JOptionPane.ERROR_MESSAGE)
                     }
                }
            },
            onManageAttachmentStorage = { vault, onReport ->
                scope.launch {
                    runCatching {
                        withContext(Dispatchers.IO) { bookmarkAttachments.repairStorageAndGetReport(vault) }
                    }.onSuccess { report ->
                        onReport(
                            "Encrypted bookmark files: ${report.attachmentCount} · " +
                                "${report.totalBytes / (1024 * 1024)} MiB · " +
                                "Missing metadata removed: ${report.removedMissingMetadata} · " +
                                "Orphan files removed: ${report.removedOrphanFiles}"
                        )
                    }.onFailure { error ->
                        onReport("Attachment storage check failed: ${error.message ?: "storage error"}")
                    }
                }
            },
            onPreviewAttachment = { vault, recordId, attachmentId ->
                scope.launch {
                    runCatching {
                        withContext(Dispatchers.IO) { bookmarkAttachments.open(vault, recordId, attachmentId) }
                    }.onFailure { error ->
                        JOptionPane.showMessageDialog(null, error.message ?: "Could not open the attachment.", "LIFELOG attachment", JOptionPane.ERROR_MESSAGE)
                    }
                }
            },
            onSyncHabitReminder = { record, removedId -> DesktopHabitReminder.sync(record, removedId) },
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
