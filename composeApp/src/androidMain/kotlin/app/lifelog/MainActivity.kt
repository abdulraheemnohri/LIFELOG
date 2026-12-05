package app.lifelog

import android.os.Bundle
import android.os.Build
import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.app.AlertDialog
import app.lifelog.media.AndroidVoiceRecorderSession
import android.provider.Settings
import app.lifelog.notifications.AndroidDailyReminder
import app.lifelog.notifications.AndroidHabitReminder
import app.lifelog.notifications.AndroidTaskReminder
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import app.lifelog.sync.AndroidLanDiscovery
import app.lifelog.sync.NearbySyncPeer
import app.lifelog.sync.AndroidTrustedDeviceStore
import app.lifelog.sync.AndroidDeviceIdentityStore
import app.lifelog.sync.AndroidAuthenticatedPairingChannel
import app.lifelog.sync.AndroidAuthenticatedSyncSession
import app.lifelog.sync.AndroidSyncArchiveService
import app.lifelog.data.DiaryRepository
import app.lifelog.domain.FeatureWorkspaceAnalytics
import app.lifelog.sync.AndroidAuthenticatedSyncCoordinator
import app.lifelog.sync.TrustedSyncDevice
import java.util.UUID
import app.lifelog.sync.PairingInvite
import app.lifelog.sync.PairingInviteCodec
import android.util.Base64
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import java.security.SecureRandom
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import androidx.fragment.app.FragmentActivity
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import app.lifelog.ocr.AndroidOcrProcessor
import app.lifelog.ocr.AndroidUrduOcrModel
import app.lifelog.security.AndroidBiometricVaultKeyStore
import app.lifelog.DiaryAttachmentItem
import app.lifelog.security.AndroidAttachmentRepository
import app.lifelog.security.VaultEncryptedDiaryRepository
import android.widget.Toast
import android.widget.ImageView
import android.graphics.BitmapFactory
import android.graphics.Bitmap
import android.view.ViewGroup
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

class MainActivity : FragmentActivity() {
    private var interactionSignal by mutableIntStateOf(0)
    private var backgroundLockSignal by mutableIntStateOf(0)
    private var pairingInvitePayload by mutableStateOf<String?>(null)
    private var scannedPairingPayload by mutableStateOf<String?>(null)
    private var pairingQrMatrix by mutableStateOf<IntArray?>(null)
    private var pairingQrSize by mutableIntStateOf(0)
    private var nearbyPeers by mutableStateOf<List<NearbySyncPeer>>(emptyList())
    private var trustedDevices by mutableStateOf<List<TrustedSyncDevice>>(emptyList())
    private val identityStore by lazy { AndroidDeviceIdentityStore(this) }
    private val localDeviceId: String by lazy { identityStore.getIdentity().deviceId }
    private val trustedStore by lazy { AndroidTrustedDeviceStore(this) }
    private var lanStatus by mutableStateOf("Not visible on local Wi-Fi")
    private var lanRegistration: AutoCloseable? = null
    private val lanDiscovery by lazy { AndroidLanDiscovery(this) }
    private val pairingChannel by lazy { AndroidAuthenticatedPairingChannel(this) }
    private val syncCoordinator by lazy { AndroidAuthenticatedSyncCoordinator() }
    private var pendingSyncSession by mutableStateOf<AndroidAuthenticatedSyncSession?>(null)
    private var pendingPeerFingerprint by mutableStateOf<String?>(null)
    private var secureSyncStatus by mutableStateOf("")
    private var syncBusy by mutableStateOf(false)
    private var syncJob: Job? = null
    private var dataRefreshSignal by mutableIntStateOf(0)
    private var ocrText by mutableStateOf<String?>(null)
    private var ocrStatus by mutableStateOf("")
    private var ocrBusy by mutableStateOf(false)
    private var ocrScript by mutableStateOf(AndroidOcrProcessor.LATIN)
    private var urduOcrModelInstalled by mutableStateOf(false)
    private var pendingOcrScript = AndroidOcrProcessor.LATIN
    private lateinit var ocrImagePicker: ActivityResultLauncher<String>
    private lateinit var ocrCameraCapture: ActivityResultLauncher<Uri>
    private var pendingOcrCameraFile: File? = null
    private var backupStatus by mutableStateOf("")
    private var backupPickerActive = false
    private val backupService by lazy { AndroidSyncArchiveService() }
    private val biometricVault by lazy { AndroidBiometricVaultKeyStore(this) }
    private var pendingExportArchive: ByteArray? = null
    private var pendingImportRepository: DiaryRepository? = null
    private var pendingImportPassphrase: CharArray? = null
    private lateinit var attachmentPicker: ActivityResultLauncher<Array<String>>
    private var pendingAttachmentVault: VaultEncryptedDiaryRepository? = null
    private var pendingAttachmentEntryId: String? = null
    private var pendingAttachmentMimeType: String = "*/*"
    private var pendingAttachmentImported: (() -> Unit)? = null
    private lateinit var backupCreateLauncher: ActivityResultLauncher<String>
    private lateinit var backupOpenLauncher: ActivityResultLauncher<Array<String>>
    private lateinit var backupVerifyLauncher: ActivityResultLauncher<Array<String>>
    private var pendingVerifyPassphrase: CharArray? = null
    private lateinit var notificationPermissionLauncher: ActivityResultLauncher<String>
    private lateinit var voicePermissionLauncher: ActivityResultLauncher<String>
    private var pendingVoiceVault: VaultEncryptedDiaryRepository? = null
    private var pendingVoiceEntryId: String? = null
    private var pendingVoiceSaved: (() -> Unit)? = null
    private lateinit var videoCaptureLauncher: ActivityResultLauncher<Intent>
    private var pendingVideoFile: File? = null
    private var pendingVideoVault: VaultEncryptedDiaryRepository? = null
    private var pendingVideoEntryId: String? = null
    private var pendingVideoSaved: (() -> Unit)? = null
    private var notificationPermissionGranted by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        cleanupStaleVideoCaptures()
        urduOcrModelInstalled = AndroidUrduOcrModel.isInstalled(this)
        notificationPermissionGranted = AndroidDailyReminder.hasNotificationPermission(this)
        notificationPermissionLauncher = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            notificationPermissionGranted = granted && AndroidDailyReminder.hasNotificationPermission(this)
            if (notificationPermissionGranted) AndroidDailyReminder.restoreAfterBoot(this)
            else AndroidDailyReminder.cancel(this)
        }
        voicePermissionLauncher = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            val vault = pendingVoiceVault
            val entryId = pendingVoiceEntryId
            val saved = pendingVoiceSaved
            pendingVoiceVault = null
            pendingVoiceEntryId = null
            pendingVoiceSaved = null
            if (granted && vault != null && entryId != null && saved != null) {
                showVoiceRecordingDialog(vault, entryId, saved)
            } else {
                Toast.makeText(this, "Microphone permission is required to record a voice note.", Toast.LENGTH_LONG).show()
            }
        }
        videoCaptureLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            val file = pendingVideoFile
            val vault = pendingVideoVault
            val entryId = pendingVideoEntryId
            val saved = pendingVideoSaved
            pendingVideoFile = null
            pendingVideoVault = null
            pendingVideoEntryId = null
            pendingVideoSaved = null
            if (result.resultCode == RESULT_OK && file != null && file.isFile && file.length() > 0L && vault != null && entryId != null && saved != null) {
                lifecycleScope.launch {
                    try {
                        withContext(Dispatchers.IO) {
                            AndroidAttachmentRepository(this@MainActivity, vault).addFromUri(
                                entryId,
                                FileProvider.getUriForFile(this@MainActivity, "$packageName.fileprovider", file)
                            )
                        }
                        saved()
                        Toast.makeText(this@MainActivity, "Video encrypted and saved to the diary.", Toast.LENGTH_SHORT).show()
                    } catch (error: Exception) {
                        Toast.makeText(this@MainActivity, error.message ?: "Could not import captured video.", Toast.LENGTH_LONG).show()
                    } finally {
                        file.delete()
                    }
                }
            } else {
                file?.delete()
                if (result.resultCode == RESULT_OK) Toast.makeText(this, "Video capture returned no usable file.", Toast.LENGTH_LONG).show()
            }
        }
        trustedDevices = runCatching { trustedStore.list() }.getOrDefault(emptyList())
        ocrScript = getSharedPreferences("lifelog_ocr", MODE_PRIVATE).getString("script", AndroidOcrProcessor.LATIN)
            ?.takeIf { it in AndroidOcrProcessor.supportedScripts } ?: AndroidOcrProcessor.LATIN
        ocrImagePicker = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
            if (uri != null) processOcrImage(uri, pendingOcrScript)
        }
        attachmentPicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            val vault = pendingAttachmentVault
            val entryId = pendingAttachmentEntryId
            val onImported = pendingAttachmentImported
            pendingAttachmentVault = null
            pendingAttachmentEntryId = null
            pendingAttachmentMimeType = "*/*"
            pendingAttachmentImported = null
            if (uri != null && vault != null && entryId != null) {
                lifecycleScope.launch {
                    try {
                        withContext(Dispatchers.IO) {
                            AndroidAttachmentRepository(this@MainActivity, vault).addFromUri(entryId, uri)
                        }
                        onImported?.invoke()
                        Toast.makeText(this@MainActivity, "Attachment encrypted and saved.", Toast.LENGTH_SHORT).show()
                    } catch (error: Exception) {
                        Toast.makeText(this@MainActivity, error.message ?: "Attachment import failed.", Toast.LENGTH_LONG).show()
                    }
                }
            }
        }
        backupCreateLauncher = registerForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
            backupPickerActive = false
            val archive = pendingExportArchive
            pendingExportArchive = null
            if (uri == null || archive == null) {
                archive?.fill(0)
                backupStatus = "Backup export was cancelled."
            } else {
                lifecycleScope.launch {
                    try {
                        withContext(Dispatchers.IO) {
                            contentResolver.openOutputStream(uri, "w")?.use { output -> output.write(archive) }
                                ?: error("Could not open the selected backup destination.")
                        }
                        backupStatus = "Encrypted backup saved successfully."
                    } catch (error: Exception) {
                        backupStatus = error.message ?: "Could not save the backup file."
                    } finally {
                        archive.fill(0)
                    }
                }
            }
        }

        backupVerifyLauncher = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            backupPickerActive = false
            val passphrase = pendingVerifyPassphrase
            pendingVerifyPassphrase = null
            if (uri == null || passphrase == null) {
                passphrase?.fill(Char.MIN_VALUE)
                backupStatus = "Backup verification was cancelled."
            } else {
                lifecycleScope.launch {
                    var bytes: ByteArray? = null
                    try {
                        bytes = withContext(Dispatchers.IO) {
                            contentResolver.openInputStream(uri)?.use { input ->
                                val out = java.io.ByteArrayOutputStream()
                                val buffer = ByteArray(64 * 1024)
                                try {
                                    var total = 0
                                    while (true) {
                                        val count = input.read(buffer)
                                        if (count < 0) break
                                        total += count
                                        require(total <= 128 * 1024 * 1024) { "Backup exceeds the 128 MiB safety limit." }
                                        out.write(buffer, 0, count)
                                    }
                                    out.toByteArray()
                                } finally {
                                    buffer.fill(0)
                                }
                            } ?: error("Could not read the selected backup file.")
                        }
                        val report = withContext(Dispatchers.IO) {
                            backupService.verifyEncryptedBackup(bytes!!, passphrase)
                        }
                        val attachmentSize = android.text.format.Formatter.formatShortFileSize(this@MainActivity, report.attachmentBytes)
                        backupStatus = "Backup verified: ${report.diaryEntries} diary entries, ${report.workspaceRecords} workspace records, ${report.attachments} attachments (${attachmentSize}). No records were imported."
                    } catch (error: Exception) {
                        backupStatus = error.message ?: "Backup verification failed."
                    } finally {
                        bytes?.fill(0)
                        passphrase.fill(Char.MIN_VALUE)
                    }
                }
            }
        }

        backupOpenLauncher = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            backupPickerActive = false
            val repo = pendingImportRepository
            val passphrase = pendingImportPassphrase
            pendingImportRepository = null
            pendingImportPassphrase = null
            if (uri == null || repo == null || passphrase == null) {
                passphrase?.fill('\u0000')
                backupStatus = "Backup restore was cancelled."
            } else {
                lifecycleScope.launch {
                    var bytes: ByteArray? = null
                    try {
                        bytes = withContext(Dispatchers.IO) {
                            contentResolver.openInputStream(uri)?.use { input ->
                                val out = java.io.ByteArrayOutputStream()
                                val buffer = ByteArray(64 * 1024)
                                var total = 0
                                while (true) {
                                    val count = input.read(buffer)
                                    if (count < 0) break
                                    total += count
                                    require(total <= 128 * 1024 * 1024) { "Backup exceeds the 128 MiB safety limit." }
                                    out.write(buffer, 0, count)
                                }
                                buffer.fill(0)
                                out.toByteArray()
                            } ?: error("Could not read the selected backup file.")
                        }
                        val vault = repo as? VaultEncryptedDiaryRepository
                            ?: error("Unlock the LIFELOG vault before restoring attachments.")
                        val attachmentRepository = AndroidAttachmentRepository(this@MainActivity, vault)
                        val result = withContext(Dispatchers.IO) {
                            backupService.importEncryptedBackup(repo, bytes!!, passphrase, attachmentRepository)
                        }
                        dataRefreshSignal++
                        backupStatus = "Restore complete: ${result.importedEntries} diary entries, ${result.importedFeatureRecords} workspace records, ${result.importedAttachments} attachments added; ${result.unchangedRecords + result.unchangedAttachments} unchanged; ${result.conflictingRecordIds.size + result.conflictingAttachmentIds.size} conflicts."
                    } catch (error: Exception) {
                        backupStatus = error.message ?: "Backup restore failed; no successful restore was confirmed."
                    } finally {
                        bytes?.fill(0)
                        passphrase.fill('\u0000')
                    }
                }
            }
        }
        ocrCameraCapture = registerForActivityResult(ActivityResultContracts.TakePicture()) { saved ->
            val file = pendingOcrCameraFile
            if (saved && file != null && file.isFile) {
                val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", file)
                processOcrImage(uri, pendingOcrScript, deleteAfterProcessing = true)
            } else {
                file?.delete()
                pendingOcrCameraFile = null
            }
        }
        setContent {
            LifelogApp(
                platformContext = this@MainActivity,
                attachmentLibrarySupported = true,
                reminderSupported = true,
                notificationPermissionGranted = notificationPermissionGranted,
                onRequestNotificationPermission = { requestNotificationPermission() },
                onOpenNotificationSettings = { openNotificationSettings() },
                onConfigureDailyReminder = { enabled, time -> configureDailyReminder(enabled, time) },
                onSyncHabitReminder = { record, removedId ->
                    if (removedId != null) AndroidHabitReminder.cancel(this@MainActivity, removedId)
                    if (record != null && record.feature == app.lifelog.domain.LifelogFeature.GOALS) {
                        val time = FeatureWorkspaceAnalytics.habitReminderTime(record)
                        if (time == null) AndroidHabitReminder.cancel(this@MainActivity, record.id)
                        else {
                            AndroidHabitReminder.schedule(this@MainActivity, record.id, time, FeatureWorkspaceAnalytics.habitReminderDays(record))
                            if (!AndroidDailyReminder.hasNotificationPermission(this@MainActivity)) requestNotificationPermission()
                        }
                    }
                },
                onSyncTaskReminder = { record, removedId ->
                    if (removedId != null) AndroidTaskReminder.cancel(this@MainActivity, removedId)
                    if (record != null && record.feature == app.lifelog.domain.LifelogFeature.TASKS) {
                        try {
                            AndroidTaskReminder.sync(this@MainActivity, record, null)
                            if (record.tags.any { it.startsWith("task-reminder-time:") } && record.targetDate != null &&
                                !AndroidDailyReminder.hasNotificationPermission(this@MainActivity)) requestNotificationPermission()
                        } catch (error: Exception) {
                            Toast.makeText(this@MainActivity, error.message ?: "Task reminder could not be scheduled.", Toast.LENGTH_LONG).show()
                        }
                    }
                },
                onTestDailyReminder = {
                    if (AndroidDailyReminder.hasNotificationPermission(this@MainActivity)) {
                        AndroidDailyReminder.showNotification(this@MainActivity)
                        Toast.makeText(this@MainActivity, "Test reminder sent.", Toast.LENGTH_SHORT).show()
                    } else {
                        Toast.makeText(this@MainActivity, "Allow notifications to test reminders.", Toast.LENGTH_SHORT).show()
                    }
                },
                onSetScreenProtection = { enabled ->
                    if (enabled) window.addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
                    else window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
                },
                onLoadAttachmentLibrary = { vault, onLoaded ->
                    lifecycleScope.launch {
                        try {
                            val items = withContext(Dispatchers.IO) {
                                AndroidAttachmentRepository(this@MainActivity, vault).listAll().map { item ->
                                    DiaryAttachmentLibraryItem(
                                        diaryEntryId = item.diaryEntryId,
                                        attachment = DiaryAttachmentItem(item.id, item.displayName, item.mimeType, item.sizeBytes)
                                    )
                                }
                            }
                            onLoaded(items)
                        } catch (error: Exception) {
                            Toast.makeText(this@MainActivity, error.message ?: "Could not load attachment library.", Toast.LENGTH_LONG).show()
                            onLoaded(emptyList())
                        }
                    }
                },
                onManageAttachmentStorage = { vault, onComplete ->
                    lifecycleScope.launch {
                        runCatching {
                            withContext(Dispatchers.IO) {
                                AndroidAttachmentRepository(this@MainActivity, vault).repairStorageAndGetReport()
                            }
                        }.onSuccess { report ->
                            val size = android.text.format.Formatter.formatShortFileSize(this@MainActivity, report.totalPlaintextBytes)
                            onComplete(
                                "Storage: ${report.attachmentCount} attachment(s), ${size}. " +
                                    "Repaired ${report.removedMissingFileRows} missing metadata row(s) and removed " +
                                    "${report.removedOrphanedFiles} stale encrypted file(s). Orphan cleanup uses a 24-hour safety window."
                            )
                        }.onFailure { error ->
                            onComplete(error.message ?: "Could not inspect attachment storage.")
                        }
                    }
                },
                onPickAttachment = { vault, entryId, mimeType, onImported ->
                    pendingAttachmentVault = vault
                    pendingAttachmentEntryId = entryId
                    pendingAttachmentMimeType = mimeType
                    pendingAttachmentImported = onImported
                    attachmentPicker.launch(arrayOf(mimeType))
                },
                onRecordVoice = { vault, entryId, onSaved -> requestVoiceRecording(vault, entryId, onSaved) },
                onCaptureVideo = { vault, entryId, onSaved -> startVideoCapture(vault, entryId, onSaved) },
                onDeleteAttachments = { vault, entryId, onDeleted ->
                    lifecycleScope.launch {
                        try {
                            withContext(Dispatchers.IO) {
                                AndroidAttachmentRepository(this@MainActivity, vault).deleteAllForEntry(entryId)
                            }
                            onDeleted()
                        } catch (error: Exception) {
                            Toast.makeText(this@MainActivity, error.message ?: "Could not remove attachments.", Toast.LENGTH_LONG).show()
                        }
                    }
                },
                onLoadAttachments = { vault, entryId, onLoaded ->
                    lifecycleScope.launch {
                        try {
                            val items = withContext(Dispatchers.IO) {
                                AndroidAttachmentRepository(this@MainActivity, vault).list(entryId).map { item ->
                                    DiaryAttachmentItem(item.id, item.displayName, item.mimeType, item.sizeBytes)
                                }
                            }
                            onLoaded(items)
                        } catch (error: Exception) {
                            Toast.makeText(this@MainActivity, error.message ?: "Could not load attachments.", Toast.LENGTH_LONG).show()
                        }
                    }
                },
                onDeleteAttachment = { vault, entryId, attachmentId, onDeleted ->
                    lifecycleScope.launch {
                        try {
                            withContext(Dispatchers.IO) {
                                AndroidAttachmentRepository(this@MainActivity, vault).delete(attachmentId)
                            }
                            onDeleted()
                            Toast.makeText(this@MainActivity, "Encrypted attachment removed.", Toast.LENGTH_SHORT).show()
                        } catch (error: Exception) {
                            Toast.makeText(this@MainActivity, error.message ?: "Could not remove attachment.", Toast.LENGTH_LONG).show()
                        }
                    }
                },
                onPreviewAttachment = { vault, entryId, attachmentId ->
                    lifecycleScope.launch {
                        var bytes: ByteArray? = null
                        var audioPayload: ByteArray? = null
                        var videoPayload: ByteArray? = null
                        var bitmap: Bitmap? = null
                        try {
                            val repository = AndroidAttachmentRepository(this@MainActivity, vault)
                            val metadata = withContext(Dispatchers.IO) { repository.list(entryId).firstOrNull { it.id == attachmentId } }
                                ?: error("Attachment metadata was not found.")
                            if (!metadata.mimeType.startsWith("image/")) {
                                bytes = withContext(Dispatchers.IO) { repository.read(attachmentId) }
                                if (metadata.mimeType.startsWith("audio/")) audioPayload = requireNotNull(bytes)
                                if (metadata.mimeType.startsWith("video/")) videoPayload = requireNotNull(bytes)
                                val isAudio = audioPayload != null
                                val isVideo = videoPayload != null
                                val isMedia = isAudio || isVideo
                                val contentUri = if (!isMedia) {
                                    app.lifelog.security.AndroidAttachmentContentProvider.register(
                                        this@MainActivity,
                                        requireNotNull(bytes),
                                        metadata.mimeType,
                                        metadata.displayName
                                    )
                                } else null
                                if (contentUri != null) bytes?.fill(0)
                                bytes = null
                                android.app.AlertDialog.Builder(this@MainActivity)
                                    .setTitle(metadata.displayName)
                                    .setItems(if (isMedia) arrayOf("Play in LIFELOG", "Open with…", "Share…") else arrayOf("Open with…", "Share…")) { _, choice ->
                                        if (isMedia && choice == 0) {
                                            if (isAudio) {
                                                val payload = audioPayload
                                                audioPayload = null
                                                if (payload != null) app.lifelog.media.AndroidAudioPlaybackDialog.show(
                                                    this@MainActivity,
                                                    metadata.displayName,
                                                    payload
                                                )
                                            } else {
                                                val payload = videoPayload
                                                videoPayload = null
                                                if (payload != null) app.lifelog.media.AndroidVideoPlaybackDialog.show(
                                                    this@MainActivity,
                                                    metadata.displayName,
                                                    payload
                                                )
                                            }
                                        } else {
                                            val mediaBytes = audioPayload ?: videoPayload
                                            val uri = contentUri ?: app.lifelog.security.AndroidAttachmentContentProvider.register(
                                                this@MainActivity,
                                                requireNotNull(mediaBytes),
                                                metadata.mimeType,
                                                metadata.displayName
                                            )
                                            audioPayload?.fill(0)
                                            audioPayload = null
                                            videoPayload?.fill(0)
                                            videoPayload = null
                                            val openChoice = if (isMedia) choice == 1 else choice == 0
                                            val externalIntent = if (openChoice) {
                                                Intent(Intent.ACTION_VIEW).apply {
                                                    setDataAndType(uri, metadata.mimeType)
                                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                                    clipData = android.content.ClipData.newUri(contentResolver, metadata.displayName, uri)
                                                }
                                            } else {
                                                Intent(Intent.ACTION_SEND).apply {
                                                    type = metadata.mimeType
                                                    putExtra(Intent.EXTRA_STREAM, uri)
                                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                                    clipData = android.content.ClipData.newUri(contentResolver, metadata.displayName, uri)
                                                }
                                            }
                                            val action = if (openChoice) externalIntent else Intent.createChooser(externalIntent, "Share attachment")
                                            runCatching { startActivity(action) }
                                                .onFailure {
                                                    Toast.makeText(
                                                        this@MainActivity,
                                                        if (openChoice) "No app can open this file type." else "No app can share this attachment.",
                                                        Toast.LENGTH_LONG
                                                    ).show()
                                                }
                                        }
                                    }
                                    .setNegativeButton("Cancel", null)
                                    .show()
                            } else {
                                bytes = withContext(Dispatchers.IO) { repository.read(attachmentId) }
                                val imageBytes = requireNotNull(bytes)
                                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                                BitmapFactory.decodeByteArray(imageBytes, 0, imageBytes.size, bounds)
                                val options = BitmapFactory.Options()
                                var sample = 1
                                while (bounds.outWidth / sample > 2048 || bounds.outHeight / sample > 2048) sample *= 2
                                options.inSampleSize = sample
                                bitmap = BitmapFactory.decodeByteArray(imageBytes, 0, imageBytes.size, options)
                                    ?: error("Could not decode this image.")
                                imageBytes.fill(0)
                                bytes = null
                                val previewBitmap = requireNotNull(bitmap)
                                val image = ImageView(this@MainActivity).apply {
                                    setImageBitmap(previewBitmap)
                                    adjustViewBounds = true
                                    scaleType = ImageView.ScaleType.FIT_CENTER
                                    layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                                }
                                android.app.AlertDialog.Builder(this@MainActivity)
                                    .setTitle(metadata.displayName)
                                    .setView(image)
                                    .setPositiveButton("Close", null)
                                    .setOnDismissListener { image.setImageDrawable(null); previewBitmap.recycle() }
                                    .show()
                                bitmap = null
                            }
                        } catch (error: Exception) {
                            Toast.makeText(this@MainActivity, error.message ?: "Could not preview attachment.", Toast.LENGTH_LONG).show()
                        } finally {
                            bytes?.fill(0)
                            audioPayload?.fill(0)
                            videoPayload?.fill(0)
                            bitmap?.recycle()
                        }
                    }
                },
                interactionSignal = interactionSignal,
                backgroundLockSignal = backgroundLockSignal,
                pairingInvitePayload = pairingInvitePayload,
                scannedPairingPayload = scannedPairingPayload,
                pairingQrMatrix = pairingQrMatrix,
                pairingQrSize = pairingQrSize,
                onCreatePairingInvite = { createPairingInvite() },
                onScanPairingQr = { scanPairingQr() },
                nearbyPeers = nearbyPeers,
                lanStatus = lanStatus,
                trustedDevices = trustedDevices,
                onForgetTrustedDevice = { forgetTrustedDevice(it) },
                onDiscoverPeers = { discoverLanPeers() },
                onStartLanVisibility = { startLanVisibility() },
                onStopLanVisibility = { stopLanVisibility() },
                pendingPeerFingerprint = pendingPeerFingerprint,
                secureSyncStatus = secureSyncStatus,
                dataRefreshSignal = dataRefreshSignal,
                onStartSecureListener = { startSecurePairingListener() },
                onConnectSecurePeer = { peer -> connectSecurePeer(peer) },
                onApproveSecureSync = { repository, send -> approveAndRunSync(repository, send) },
                onRejectSecurePeer = { rejectPendingPeer() },
                ocrText = ocrText,
                ocrStatus = ocrStatus,
                ocrBusy = ocrBusy,
                ocrAvailable = true,
                ocrScript = ocrScript,
                onOcrScriptChange = { script ->
                    if (script in AndroidOcrProcessor.supportedScripts) {
                        ocrScript = script
                        getSharedPreferences("lifelog_ocr", MODE_PRIVATE).edit().putString("script", script).apply()
                    }
                },
                onStartOcr = { script ->
                    pendingOcrScript = script
                    ocrImagePicker.launch("image/*")
                },
                onStartOcrCamera = { script -> startOcrCamera(script) },
                urduOcrModelInstalled = urduOcrModelInstalled,
                urduOcrModelControlsEnabled = true,
                onDownloadOcrModel = {
                    lifecycleScope.launch {
                        ocrBusy = true
                        ocrStatus = "Downloading and verifying the Urdu OCR model..."
                        try {
                            withContext(Dispatchers.IO) {
                                AndroidUrduOcrModel.download(this@MainActivity) { percent ->
                                    runOnUiThread { ocrStatus = "Downloading Urdu OCR model: $percent%" }
                                }
                            }
                            urduOcrModelInstalled = AndroidUrduOcrModel.isInstalled(this@MainActivity)
                            ocrStatus = if (urduOcrModelInstalled) "Urdu OCR model installed and integrity verified. Urdu text recognition is now available offline." else "Urdu OCR model installation could not be verified."
                        } catch (error: Exception) {
                            ocrStatus = error.message ?: "Urdu OCR model download failed."
                        } finally {
                            ocrBusy = false
                        }
                    }
                },
                onDeleteOcrModel = {
                    runCatching { AndroidUrduOcrModel.delete(this) }
                        .onSuccess {
                            urduOcrModelInstalled = false
                            ocrStatus = "Urdu OCR model removed. Other bundled OCR scripts are unchanged."
                        }
                        .onFailure { error ->
                            ocrStatus = error.message ?: "Could not remove the Urdu OCR model."
                        }
                },
                backupStatus = backupStatus,
                onExportBackup = { repository, passphrase -> exportEncryptedBackup(repository, passphrase) },
                onImportBackup = { repository, passphrase -> startEncryptedBackupRestore(repository, passphrase) },
                onVerifyBackup = { passphrase -> startEncryptedBackupVerification(passphrase) },
                onClearOcr = { ocrText = null; ocrStatus = "" },
                biometricAvailable = runCatching { biometricVault.isAvailable() }.getOrDefault(false),
                biometricEnrolled = runCatching { biometricVault.isEnrolled() }.getOrDefault(false),
                onBiometricUnlock = { callback -> biometricVault.unlock(callback) },
                onEnableBiometric = { key, callback -> biometricVault.enroll(key, callback) },
                onDisableBiometric = { biometricVault.clear() }
            )
        }
    }



    private fun cleanupStaleVideoCaptures() {
        val directory = File(cacheDir, "video_capture")
        val cutoff = System.currentTimeMillis() - 24 * 60 * 60 * 1000L
        directory.listFiles()?.forEach { file ->
            if (file.isFile && file.lastModified() < cutoff) file.delete()
        }
    }

    private fun startVideoCapture(vault: VaultEncryptedDiaryRepository, entryId: String, onSaved: () -> Unit) {
        if (!packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY)) {
            Toast.makeText(this, "No camera is available on this device.", Toast.LENGTH_LONG).show()
            return
        }
        val captureIntent = Intent(android.provider.MediaStore.ACTION_VIDEO_CAPTURE)
        if (captureIntent.resolveActivity(packageManager) == null) {
            Toast.makeText(this, "No compatible camera app is installed.", Toast.LENGTH_LONG).show()
            return
        }
        val directory = File(cacheDir, "video_capture").apply { mkdirs() }
        val file = File.createTempFile("lifelog_video_", ".mp4", directory)
        val outputUri = FileProvider.getUriForFile(this, "$packageName.fileprovider", file)
        pendingVideoFile = file
        pendingVideoVault = vault
        pendingVideoEntryId = entryId
        pendingVideoSaved = onSaved
        val intent = captureIntent.apply {
            putExtra(android.provider.MediaStore.EXTRA_OUTPUT, outputUri)
            putExtra(android.provider.MediaStore.EXTRA_DURATION_LIMIT, 120)
            putExtra(android.provider.MediaStore.EXTRA_VIDEO_QUALITY, 0)
            addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_READ_URI_PERMISSION)
            clipData = android.content.ClipData.newUri(contentResolver, "LIFELOG video capture", outputUri)
        }
        try {
            videoCaptureLauncher.launch(intent)
        } catch (error: Exception) {
            pendingVideoFile = null
            pendingVideoVault = null
            pendingVideoEntryId = null
            pendingVideoSaved = null
            file.delete()
            Toast.makeText(this, error.message ?: "Could not start video capture.", Toast.LENGTH_LONG).show()
        }
    }

    private fun requestVoiceRecording(vault: VaultEncryptedDiaryRepository, entryId: String, onSaved: () -> Unit) {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            showVoiceRecordingDialog(vault, entryId, onSaved)
        } else {
            pendingVoiceVault = vault
            pendingVoiceEntryId = entryId
            pendingVoiceSaved = onSaved
            voicePermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    private fun showVoiceRecordingDialog(vault: VaultEncryptedDiaryRepository, entryId: String, onSaved: () -> Unit) {
        val session = AndroidVoiceRecorderSession()
        var recording = false
        val dialog = AlertDialog.Builder(this)
            .setTitle("Record voice note")
            .setMessage("Up to 10 minutes. Audio is captured through an in-memory pipe and saved into the encrypted vault; no plaintext recording file is created.")
            .setPositiveButton("Start recording", null)
            .setNegativeButton("Cancel") { _, _ -> session.cancel() }
            .create()
        dialog.setOnDismissListener { session.cancel() }
        dialog.setOnShowListener {
            val action = dialog.getButton(AlertDialog.BUTTON_POSITIVE)
            action.setOnClickListener {
                if (!recording) {
                    try {
                        session.start()
                        recording = true
                        action.text = "Stop & save"
                        dialog.setMessage("Recording… Tap Stop & save when finished. Maximum duration: 10 minutes.")
                    } catch (error: Exception) {
                        session.cancel()
                        Toast.makeText(this, error.message ?: "Could not start voice recording.", Toast.LENGTH_LONG).show()
                    }
                } else {
                    var audio: ByteArray? = null
                    try {
                        audio = session.stop()
                        recording = false
                        dialog.dismiss()
                        val bytes = requireNotNull(audio)
                        lifecycleScope.launch {
                            try {
                                withContext(Dispatchers.IO) {
                                    AndroidAttachmentRepository(this@MainActivity, vault).add(
                                        entryId,
                                        "Voice note ${System.currentTimeMillis()}.m4a",
                                        "audio/mp4",
                                        bytes
                                    )
                                }
                                onSaved()
                                Toast.makeText(this@MainActivity, "Voice note encrypted and saved.", Toast.LENGTH_SHORT).show()
                            } catch (error: Exception) {
                                Toast.makeText(this@MainActivity, error.message ?: "Could not save voice note.", Toast.LENGTH_LONG).show()
                            } finally {
                                bytes.fill(0)
                            }
                        }
                    } catch (error: Exception) {
                        audio?.fill(0)
                        session.cancel()
                        recording = false
                        Toast.makeText(this, error.message ?: "Could not finish voice recording.", Toast.LENGTH_LONG).show()
                    }
                }
            }
        }
        dialog.show()
    }

    private fun exportEncryptedBackup(repository: DiaryRepository, passphrase: CharArray) {
        lifecycleScope.launch {
            backupStatus = "Encrypting complete backup on this device…"
            try {
                val vault = repository as? VaultEncryptedDiaryRepository
                    ?: error("Unlock the LIFELOG vault before exporting attachments.")
                val attachmentRepository = AndroidAttachmentRepository(this@MainActivity, vault)
                val archive = withContext(Dispatchers.IO) {
                    backupService.exportEncryptedBackup(repository, passphrase, attachmentRepository)
                }
                pendingExportArchive?.fill(0)
                pendingExportArchive = archive
                backupPickerActive = true
                backupCreateLauncher.launch("LIFELOG-backup.lifebackup")
            } catch (error: Exception) {
                passphrase.fill('\u0000')
                backupStatus = error.message ?: "Backup export failed."
            }
        }
    }


    private fun startEncryptedBackupVerification(passphrase: CharArray) {
        pendingVerifyPassphrase?.fill(Char.MIN_VALUE)
        pendingVerifyPassphrase = passphrase
        backupStatus = "Select the encrypted LIFELOG backup file to verify."
        backupPickerActive = true
        backupVerifyLauncher.launch(arrayOf("application/octet-stream", "application/*"))
    }

    private fun startEncryptedBackupRestore(repository: DiaryRepository, passphrase: CharArray) {
        pendingImportPassphrase?.fill('\u0000')
        pendingImportRepository = repository
        pendingImportPassphrase = passphrase
        backupStatus = "Select an encrypted LIFELOG backup file."
        backupPickerActive = true
        backupOpenLauncher.launch(arrayOf("application/octet-stream", "application/*"))
    }

    private fun startOcrCamera(script: String) {
        if (ocrBusy) return
        pendingOcrScript = script
        runCatching {
            val directory = File(cacheDir, "ocr").apply { mkdirs() }
            val file = File.createTempFile("lifelog-ocr-", ".jpg", directory)
            pendingOcrCameraFile?.delete()
            pendingOcrCameraFile = file
            val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", file)
            ocrCameraCapture.launch(uri)
        }.onFailure { error ->
            pendingOcrCameraFile?.delete()
            pendingOcrCameraFile = null
            ocrStatus = error.message ?: "Could not start the camera."
        }
    }

    private fun processOcrImage(uri: Uri, script: String, deleteAfterProcessing: Boolean = false) {
        if (ocrBusy) return
        lifecycleScope.launch {
            ocrBusy = true
            ocrText = null
            ocrStatus = "Reading image on this device…"
            try {
                val text = withContext(Dispatchers.IO) {
                    AndroidOcrProcessor.recognize(this@MainActivity, uri, script)
                }
                ocrText = text
                ocrStatus = if (text.isBlank()) "No readable text was detected. Try a sharper, well-lit image." else "Text extracted locally. Review it before saving."
            } catch (error: Exception) {
                ocrStatus = error.message ?: "OCR could not read this image."
            } finally {
                ocrBusy = false
                if (deleteAfterProcessing) pendingOcrCameraFile?.delete()
                if (deleteAfterProcessing) pendingOcrCameraFile = null
            }
        }
    }

    private fun startSecurePairingListener() {
        val invite = PairingInviteCodec.parse(pairingInvitePayload, System.currentTimeMillis())
        if (invite == null) {
            secureSyncStatus = "Generate a fresh QR invite before starting secure pairing."
            return
        }
        pairingChannel.stopListening()
        pendingSyncSession?.close()
        pendingSyncSession = null
        pendingPeerFingerprint = null
        if (lanRegistration == null) startLanVisibility()
        secureSyncStatus = "Waiting for a device to connect on this Wi-Fi network…"
        lifecycleScope.launch {
            runCatching { pairingChannel.acceptSession(38472, invite) }
                .onSuccess { session ->
                    pendingSyncSession?.close()
                    pendingSyncSession = session
                    pairingInvitePayload = null
                    pendingPeerFingerprint = session.peerFingerprint
                    secureSyncStatus = "Authenticated device connected. Compare the fingerprint on both devices, then approve."
                }
                .onFailure { error ->
                    pairingInvitePayload = null
                    secureSyncStatus = error.message ?: "Secure pairing failed or timed out. Generate a new invite before retrying."
                }
        }
    }

    private fun connectSecurePeer(peer: NearbySyncPeer) {
        val invite = PairingInviteCodec.parse(scannedPairingPayload, System.currentTimeMillis())
        if (invite == null) {
            secureSyncStatus = "Scan a currently valid QR invite first."
            return
        }
        secureSyncStatus = "Connecting securely to ${peer.serviceName}…"
        lifecycleScope.launch {
            runCatching { pairingChannel.connectSession(peer.hostAddress, peer.port, invite) }
                .onSuccess { session ->
                    scannedPairingPayload = null
                    pendingSyncSession?.close()
                    pendingSyncSession = session
                    pendingPeerFingerprint = session.peerFingerprint
                    secureSyncStatus = "Authenticated device connected. Compare the fingerprint on both devices, then approve."
                }
                .onFailure { error ->
                    scannedPairingPayload = null
                    secureSyncStatus = error.message ?: "Secure connection failed. Scan a fresh invite before retrying."
                }
        }
    }

    private fun approveAndRunSync(repository: app.lifelog.data.DiaryRepository, send: Boolean) {
        if (syncBusy) {
            secureSyncStatus = "A sync operation is already running."
            return
        }
        val session = pendingSyncSession
        if (session == null || !session.isConnected()) {
            secureSyncStatus = "No authenticated peer session is active. Pair again."
            return
        }
        syncBusy = true
        secureSyncStatus = "Waiting for approval on the other device…"
        syncJob = lifecycleScope.launch {
            runCatching {
                val attachmentRepository = (repository as? VaultEncryptedDiaryRepository)?.let {
                    AndroidAttachmentRepository(this@MainActivity, it)
                }
                if (send) {
                    val receipt = syncCoordinator.sendDiaryArchive(
                        session, repository, trustedStore,
                        "LIFELOG device ${session.peerDeviceId.take(8)}",
                        userApprovedPeer = true,
                        attachmentRepository = attachmentRepository
                    )
                    "Sync confirmed: receiver imported ${receipt.importedEntries} diary entries and ${receipt.importedFeatureRecords} workspace records; ${receipt.conflictingRecords} conflicts need review."
                } else {
                    val result = syncCoordinator.receiveAndImportDiaryArchive(
                        session, repository, trustedStore,
                        "LIFELOG device ${session.peerDeviceId.take(8)}",
                        userApprovedPeer = true,
                        attachmentRepository = attachmentRepository
                    )
                    dataRefreshSignal++
                    "Sync finished: ${result.importedEntries} diary entries, ${result.importedFeatureRecords} workspace records and ${result.importedAttachments} attachments imported; ${result.unchangedAttachments} attachments unchanged; ${result.conflictingRecordIds.size + result.conflictingAttachmentIds.size} conflicts need review."
                }
            }.onSuccess { message ->
                secureSyncStatus = message
                trustedDevices = runCatching { trustedStore.list() }.getOrDefault(trustedDevices)
                pendingSyncSession?.close()
                pendingSyncSession = null
                pendingPeerFingerprint = null
                syncBusy = false
                syncJob = null
            }.onFailure { error ->
                secureSyncStatus = error.message ?: "Sync failed. No successful transfer was confirmed."
                pendingSyncSession?.close()
                pendingSyncSession = null
                pendingPeerFingerprint = null
                syncBusy = false
                syncJob = null
            }
        }
    }

    private fun rejectPendingPeer() {
        syncJob?.cancel()
        syncJob = null
        pendingSyncSession?.close()
        pendingSyncSession = null
        pendingPeerFingerprint = null
        syncBusy = false
        secureSyncStatus = "Connection rejected. No diary archive was sent."
    }

    private fun startLanVisibility() {
        runCatching {
            lanRegistration?.close()
            lanRegistration = lanDiscovery.advertise(38472, localDeviceId) { status -> runOnUiThread { lanStatus = status } }
            lanStatus = "Starting local Wi-Fi visibility…"
        }.onFailure { lanStatus = it.message ?: "Could not advertise on local Wi-Fi." }
    }

    private fun stopLanVisibility() {
        pairingChannel.stopListening()
        runCatching { lanRegistration?.close() }
        lanRegistration = null
        lanStatus = "Not visible on local Wi-Fi"
    }

    private fun discoverLanPeers() {
        lifecycleScope.launch {
            lanStatus = "Searching this Wi-Fi network…"
            runCatching { lanDiscovery.discoverPeers() }
                .onSuccess { peers ->
                    nearbyPeers = peers
                    val now = System.currentTimeMillis()
                    peers.forEach { peer -> runCatching { trustedStore.updateLastSeen(peer.deviceId, now) } }
                    trustedDevices = runCatching { trustedStore.list() }.getOrDefault(trustedDevices)
                    lanStatus = if (peers.isEmpty()) "No LIFELOG devices found. Make the other device visible on the same Wi-Fi." else "Found ${peers.size} LIFELOG device(s) on this network."
                }
                .onFailure { lanStatus = it.message ?: "Wi-Fi discovery failed." }
        }
    }

    private fun createPairingInvite() {
        val random = ByteArray(16)
        SecureRandom().nextBytes(random)
        val token = Base64.encodeToString(random, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
        random.fill(0)
        val expiresAt = System.currentTimeMillis() + 5 * 60 * 1000L
        val payload = PairingInviteCodec.encode(PairingInvite(expiresAt, token))
        pairingInvitePayload = payload
        val matrix = QRCodeWriter().encode(payload, BarcodeFormat.QR_CODE, 480, 480, mapOf(EncodeHintType.MARGIN to 2))
        pairingQrSize = matrix.width
        pairingQrMatrix = IntArray(matrix.width * matrix.height) { index ->
            if (matrix[index % matrix.width, index / matrix.width]) 1 else 0
        }
    }

    /** Google Play services barcode scanner; the scanner UI owns camera access. */
    private fun scanPairingQr() {
        GmsBarcodeScanning.getClient(this).startScan()
            .addOnSuccessListener { barcode -> scannedPairingPayload = barcode.rawValue }
            .addOnFailureListener { scannedPairingPayload = null }
    }

    private fun forgetTrustedDevice(deviceId: String) {
        runCatching { trustedStore.forget(deviceId) }
            .onSuccess { trustedDevices = trustedStore.list() }
            .onFailure { lanStatus = it.message ?: "Could not forget trusted device." }
    }

    /** Refresh vault inactivity deadline for foreground user input. */
    private fun requestNotificationPermission() {
        if (Build.VERSION.SDK_INT < 33) {
            notificationPermissionGranted = true
            AndroidDailyReminder.restoreAfterBoot(this)
            return
        }
        if (AndroidDailyReminder.hasRuntimeNotificationPermission(this)) {
            notificationPermissionGranted = AndroidDailyReminder.hasNotificationPermission(this)
            if (notificationPermissionGranted) AndroidDailyReminder.restoreAfterBoot(this)
            else openNotificationSettings()
        } else {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    private fun openNotificationSettings() {
        val intent = if (Build.VERSION.SDK_INT >= 26) {
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
        } else {
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))
        }
        runCatching { startActivity(intent) }
            .onFailure { Toast.makeText(this, "Open LIFELOG's notification permission from Android App settings.", Toast.LENGTH_LONG).show() }
    }

    private fun configureDailyReminder(enabled: Boolean, time: String) {
        runCatching {
            val wasEnabled = getSharedPreferences(AndroidDailyReminder.PREFS, MODE_PRIVATE)
                .getBoolean(AndroidDailyReminder.KEY_ENABLED, false)
            AndroidDailyReminder.configure(this, enabled, time)
            notificationPermissionGranted = AndroidDailyReminder.hasNotificationPermission(this)
            if (enabled && !wasEnabled && !notificationPermissionGranted) requestNotificationPermission()
        }.onFailure { error ->
            Toast.makeText(this, error.message ?: "Could not configure daily reminder.", Toast.LENGTH_LONG).show()
        }
    }

    override fun onResume() {
        super.onResume()
        val granted = AndroidDailyReminder.hasNotificationPermission(this)
        notificationPermissionGranted = granted
        if (granted) AndroidDailyReminder.restoreAfterBoot(this)
    }

    override fun onUserInteraction() {
        super.onUserInteraction()
        interactionSignal++
    }

    /** Lock before the Activity becomes hidden, including app switching and screen lock. */
    override fun onStop() {
        stopLanVisibility()
        syncJob?.cancel()
        syncJob = null
        pendingSyncSession?.close()
        pendingSyncSession = null
        pendingPeerFingerprint = null
        syncBusy = false
        if (!backupPickerActive) backgroundLockSignal++
        super.onStop()
    }
}
