package app.lifelog

import androidx.compose.foundation.layout.*
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.platform.LocalUriHandler
import app.lifelog.domain.*
import app.lifelog.data.*
import app.lifelog.security.VaultEncryptedDiaryRepository
import app.lifelog.security.VaultStartupPolicy
import app.lifelog.sync.SyncCenterDialog
import app.lifelog.sync.SyncOptionsDialog
import app.lifelog.ui.components.InsightStatCard
import app.lifelog.ui.components.FuturisticSectionHeader
import app.lifelog.ui.components.FuturisticWorkspaceTile
import app.lifelog.ui.components.WorkspaceEmptyState
import app.lifelog.ui.components.WorkspaceHero
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.datetime.Clock
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

data class DiaryAttachmentItem(
    val id: String,
    val displayName: String,
    val mimeType: String,
    val sizeBytes: Long
)

data class DiaryAttachmentLibraryItem(
    val diaryEntryId: String,
    val attachment: DiaryAttachmentItem
)

private val LocalLifelogMotion = staticCompositionLocalOf { true }

@Composable
fun LifelogApp(
    platformContext: Any? = null,
    interactionSignal: Int = 0,
    backgroundLockSignal: Int = 0,
    pairingInvitePayload: String? = null,
    scannedPairingPayload: String? = null,
    pairingQrMatrix: IntArray? = null,
    pairingQrSize: Int = 0,
    onCreatePairingInvite: () -> Unit = {},
    onScanPairingQr: () -> Unit = {},
    nearbyPeers: List<app.lifelog.sync.NearbySyncPeer> = emptyList(),
    lanStatus: String = "",
    trustedDevices: List<app.lifelog.sync.TrustedSyncDevice> = emptyList(),
    onForgetTrustedDevice: (String) -> Unit = {},
    onDiscoverPeers: () -> Unit = {},
    onStartLanVisibility: () -> Unit = {},
    onStopLanVisibility: () -> Unit = {},
    pendingPeerFingerprint: String? = null,
    secureSyncStatus: String = "",
    dataRefreshSignal: Int = 0,
    onStartSecureListener: () -> Unit = {},
    onConnectSecurePeer: (app.lifelog.sync.NearbySyncPeer) -> Unit = {},
    onApproveSecureSync: (DiaryRepository, Boolean) -> Unit = { _, _ -> },
    onRejectSecurePeer: () -> Unit = {},
    ocrText: String? = null,
    ocrStatus: String = "",
    ocrBusy: Boolean = false,
    ocrAvailable: Boolean = false,
    urduOcrModelInstalled: Boolean = false,
    urduOcrModelControlsEnabled: Boolean = false,
    ocrScript: String = "LATIN",
    onOcrScriptChange: (String) -> Unit = {},
    onStartOcr: (String) -> Unit = {},
    onStartOcrCamera: (String) -> Unit = {},
    onClearOcr: () -> Unit = {},
    onDownloadOcrModel: () -> Unit = {},
    onDeleteOcrModel: () -> Unit = {},
    backupStatus: String = "",
    onExportBackup: (DiaryRepository, CharArray) -> Unit = { _, pass -> pass.fill('\u0000') },
    onImportBackup: (DiaryRepository, CharArray) -> Unit = { _, pass -> pass.fill('\u0000') },
    onVerifyBackup: (CharArray) -> Unit = { pass -> pass.fill(Char.MIN_VALUE) },
    biometricAvailable: Boolean = false,
    biometricEnrolled: Boolean = false,
    reminderSupported: Boolean = false,
    notificationPermissionGranted: Boolean = false,
    onRequestNotificationPermission: () -> Unit = {},
    onOpenNotificationSettings: () -> Unit = {},
    onConfigureDailyReminder: (Boolean, String) -> Unit = { _, _ -> },
    onSyncHabitReminder: (FeatureRecord?, String?) -> Unit = { _, _ -> },
    onSyncTaskReminder: (FeatureRecord?, String?) -> Unit = { _, _ -> },
    onTestDailyReminder: () -> Unit = {},
    onSetScreenProtection: (Boolean) -> Unit = {},
    onBiometricUnlock: (((ByteArray?, String?) -> Unit) -> Unit) = {},
    onEnableBiometric: (ByteArray, (Boolean, String?) -> Unit) -> Unit = { key, result -> key.fill(0); result(false, "Biometric unlock is unavailable.") },
    onDisableBiometric: () -> Unit = {},
    onPickAttachment: (VaultEncryptedDiaryRepository, String, String, () -> Unit) -> Unit = { _, _, _, done -> done() },
    onRecordVoice: (VaultEncryptedDiaryRepository, String, () -> Unit) -> Unit = { _, _, done -> done() },
    onCaptureVideo: (VaultEncryptedDiaryRepository, String, () -> Unit) -> Unit = { _, _, done -> done() },
    onDeleteAttachments: (VaultEncryptedDiaryRepository, String, () -> Unit) -> Unit = { _, _, done -> done() },
    onLoadAttachments: (VaultEncryptedDiaryRepository, String, (List<DiaryAttachmentItem>) -> Unit) -> Unit = { _, _, done -> done(emptyList()) },
    onDeleteAttachment: (VaultEncryptedDiaryRepository, String, String, () -> Unit) -> Unit = { _, _, _, done -> done() },
    attachmentLibrarySupported: Boolean = false,
    onPreviewAttachment: (VaultEncryptedDiaryRepository, String, String) -> Unit = { _, _, _ -> },
    onLoadAttachmentLibrary: (VaultEncryptedDiaryRepository, (List<DiaryAttachmentLibraryItem>) -> Unit) -> Unit = { _, done -> done(emptyList()) },
    onManageAttachmentStorage: (VaultEncryptedDiaryRepository, (String) -> Unit) -> Unit = { _, done -> done("Attachment storage management is unavailable on this platform.") }
) {
    var selected by remember { mutableStateOf(LifelogFeature.JOURNAL) }
    var dashboardOpen by remember { mutableStateOf(true) }
    var moreMenuOpen by remember { mutableStateOf(false) }
    var dark by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }
    var changePassphraseOpen by remember { mutableStateOf(false) }
    var backupDialogMode by remember { mutableStateOf<String?>(null) }
    var syncCenterOpen by remember { mutableStateOf(false) }
    var syncOptionsOpen by remember { mutableStateOf(false) }
    var syncOptions by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var search by remember { mutableStateOf("") }
    var editing by remember { mutableStateOf<DiaryEntry?>(null) }
    var editorOpen by remember { mutableStateOf(false) }
    var ocrDraftText by remember { mutableStateOf("") }
    val entries = remember { mutableStateListOf<DiaryEntry>() }
    val attachmentItems = remember { mutableStateMapOf<String, List<DiaryAttachmentItem>>() }
    val attachmentExpanded = remember { mutableStateMapOf<String, Boolean>() }
    val featureRecords = remember { mutableStateListOf<FeatureRecord>() }
    var featureEditor by remember { mutableStateOf<FeatureRecord?>(null) }
    var featureEditorOpen by remember { mutableStateOf(false) }
    var repository by remember { mutableStateOf<VaultEncryptedDiaryRepository?>(null) }
    var vaultConfigured by remember { mutableStateOf(false) }
    var vaultSetupRequested by remember { mutableStateOf(false) }
    var recoveryConfigured by remember { mutableStateOf(false) }
    var vaultUnlocked by remember { mutableStateOf(false) }
    var vaultBusy by remember { mutableStateOf(false) }
    var biometricEnabled by remember { mutableStateOf(biometricEnrolled) }
    var vaultMessage by remember { mutableStateOf<String?>(null) }
    var storageMessage by remember { mutableStateOf<String?>(null) }
    var attachmentStorageStatus by remember { mutableStateOf<String?>(null) }
    var attachmentLibraryOpen by remember { mutableStateOf(false) }
    var attachmentLibraryItems by remember { mutableStateOf<List<DiaryAttachmentLibraryItem>>(emptyList()) }
    var attachmentLibraryLoading by remember { mutableStateOf(false) }
    var recoveryCredentialDisplay by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(vaultUnlocked) {
        if (!vaultUnlocked) {
            attachmentLibraryItems = emptyList()
            attachmentLibraryOpen = false
            attachmentLibraryLoading = false
        }
    }

    LaunchedEffect(biometricEnrolled) { biometricEnabled = biometricEnrolled }

    LaunchedEffect(platformContext) {
        try {
            val storage = createDiaryRepository(platformContext)
            val repo = VaultEncryptedDiaryRepository(storage) { Clock.System.now().toEpochMilliseconds() }
            repo.initialize()
            repository = repo
            vaultConfigured = repo.isVaultConfigured
            recoveryConfigured = repo.hasRecoveryCredential
            val startup = VaultStartupPolicy.initialState(repo.isVaultConfigured)
            vaultUnlocked = startup.vaultUnlocked
            vaultSetupRequested = startup.vaultSetupRequested
            storageMessage = null
        } catch (error: Exception) {
            storageMessage = "Local database could not open: ${error.message ?: "storage error"}"
        }
    }

    // Activity touch events refresh the vault's five-minute inactivity deadline.
    LaunchedEffect(interactionSignal, repository, vaultUnlocked) {
        if (vaultUnlocked && interactionSignal > 0) {
            runCatching { repository?.touchVault() }
        }
    }

    // Poll the controller so an idle timeout actually clears private content from the UI.
    LaunchedEffect(repository, vaultUnlocked, vaultConfigured) {
        if (vaultUnlocked && vaultConfigured) {
            while (true) {
                delay(15_000)
                if (repository?.isUnlocked != true) {
                    vaultUnlocked = false
                    entries.clear()
                    featureRecords.clear()
                    editing = null
                    featureEditor = null
                    editorOpen = false
                    featureEditorOpen = false
                    vaultMessage = "Vault locked after inactivity. Unlock to continue."
                    break
                }
            }
        }
    }

    // Android Activity.onStop increments this signal before the app leaves the foreground.
    LaunchedEffect(backgroundLockSignal, vaultConfigured) {
        if (backgroundLockSignal > 0 && vaultConfigured) {
            recoveryCredentialDisplay = null
            repository?.lockVault()
            vaultUnlocked = false
            entries.clear()
            featureRecords.clear()
            editing = null
            featureEditor = null
            editorOpen = false
            featureEditorOpen = false
            vaultMessage = "Vault locked because LIFELOG left the foreground."
        }
    }
    suspend fun loadPrivateData(repo: VaultEncryptedDiaryRepository) {
        entries.clear()
        entries.addAll(repo.listEntries())
        featureRecords.clear()
        featureRecords.addAll(repo.listFeatureRecords())
    }
    LaunchedEffect(dataRefreshSignal, repository, vaultUnlocked) {
        if (dataRefreshSignal > 0 && vaultUnlocked) {
            repository?.let { runCatching { loadPrivateData(it) } }
        }
    }
    // Plain local mode uses the same repository without requiring a passphrase.
    LaunchedEffect(repository, vaultUnlocked, vaultConfigured) {
        if (vaultUnlocked && !vaultConfigured) {
            repository?.let { runCatching { loadPrivateData(it) } }
        }
    }
    fun unlockOrCreateVault(passphrase: CharArray, create: Boolean) {
        scope.launch {
            vaultBusy = true
            vaultMessage = null
            try {
                val repo = repository ?: error("Local database is not ready")
                if (create) repo.createVault(passphrase) else repo.unlockVault(passphrase)
                vaultConfigured = true
                loadPrivateData(repo)
                vaultUnlocked = true
                vaultSetupRequested = false
                vaultMessage = null
            } catch (error: Exception) {
                passphrase.fill('\u0000')
                repository?.lockVault()
                vaultConfigured = repository?.isVaultConfigured == true
                vaultUnlocked = false
                entries.clear()
                featureRecords.clear()
                vaultMessage = error.message ?: "Vault operation failed."
            } finally {
                vaultBusy = false
            }
        }
    }
    DisposableEffect(repository) {
        onDispose { repository?.close() }
    }
    var motionEnabled by remember { mutableStateOf(true) }
    var compact by remember { mutableStateOf(false) }
    var textSizePercent by remember { mutableStateOf(100) }
    var accentTheme by remember { mutableStateOf("FOREST") }
    var journalSavedOnly by remember { mutableStateOf(false) }
    var journalMoodFilter by remember { mutableStateOf("ALL") }
    var journalSortOrder by remember { mutableStateOf("newest") }
    var workspaceSorts by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var workspaceGoalFilters by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var autoLockMinutes by remember { mutableStateOf(5) }
    var ocrEnabled by remember { mutableStateOf(true) }
    var dailyReminderEnabled by remember { mutableStateOf(false) }
    var dailyReminderTime by remember { mutableStateOf("20:30") }
    var screenProtectionEnabled by remember { mutableStateOf(false) }
    var settingsMessage by remember { mutableStateOf<String?>(null) }
    var demoDataStatus by remember { mutableStateOf<String?>(null) }
    var vaultIntegrityReport by remember { mutableStateOf<app.lifelog.security.VaultIntegrityReport?>(null) }
    var vaultIntegrityBusy by remember { mutableStateOf(false) }

    LaunchedEffect(repository) {
        val repo = repository ?: return@LaunchedEffect
        try {
            val saved = repo.readSettings()
            dark = saved["appearance.dark"]?.toBooleanStrictOrNull() ?: dark
            motionEnabled = saved["appearance.motion"]?.toBooleanStrictOrNull() ?: motionEnabled
            compact = saved["appearance.compact"]?.toBooleanStrictOrNull() ?: compact
            textSizePercent = saved["accessibility.textSizePercent"]?.toIntOrNull()?.takeIf { it in setOf(85, 100, 115, 130) } ?: textSizePercent
            accentTheme = saved["appearance.accent"]?.takeIf { it in setOf("FOREST", "OCEAN", "VIOLET", "SUNSET", "EMERALD", "ROSE", "AMBER", "CYAN", "INDIGO") } ?: accentTheme
            journalSavedOnly = saved["journal.savedOnly"]?.toBooleanStrictOrNull() ?: journalSavedOnly
            journalMoodFilter = saved["journal.moodFilter"]?.takeIf { it == "ALL" || Mood.entries.any { mood -> mood.name == it } } ?: "ALL"
            journalSortOrder = saved["journal.sortOrder"]?.takeIf { it in setOf("newest", "oldest", "saved") } ?: journalSortOrder
            workspaceSorts = saved.filterKeys { it.startsWith("workspace.sort.") }
                .mapValues { (_, value) -> value.takeIf { it in setOf("newest", "oldest", "due") } ?: "newest" }
            workspaceGoalFilters = saved.filterKeys { it.startsWith("workspace.goalFilter.") }
                .mapValues { (_, value) -> value.takeIf { it in setOf("all", "active", "completed", "overdue") } ?: "all" }
            autoLockMinutes = saved["security.autoLockMinutes"]?.toIntOrNull()?.coerceIn(1, 60) ?: autoLockMinutes
            ocrEnabled = saved["ocr.enabled"]?.toBooleanStrictOrNull() ?: true
            dailyReminderEnabled = saved["reminder.daily.enabled"]?.toBooleanStrictOrNull() ?: false
            dailyReminderTime = saved["reminder.daily.time"]?.takeIf { it.matches(Regex("^(?:[01]\\d|2[0-3]):[0-5]\\d$")) } ?: "20:30"
            screenProtectionEnabled = saved["privacy.screenProtection"]?.toBooleanStrictOrNull() ?: false
            onSetScreenProtection(screenProtectionEnabled)
            onConfigureDailyReminder(dailyReminderEnabled, dailyReminderTime)
            repo.setAutoLockTimeoutMinutes(autoLockMinutes)
            syncOptions = saved.filterKeys { it.startsWith("sync.") }
        } catch (error: Exception) {
            settingsMessage = "Settings could not be loaded: ${error.message ?: "storage error"}"
        }
    }
    fun persistSyncOption(key: String, value: String) {
        syncOptions = syncOptions + (key to value)
        scope.launch {
            try {
                (repository ?: error("Local database is not ready")).writeSetting(key, value)
                settingsMessage = null
            } catch (error: Exception) {
                settingsMessage = "Sync option was not saved: ${error.message ?: "storage error"}"
            }
        }
    }
    fun persistTextSetting(key: String, value: String) {
        scope.launch {
            try {
                (repository ?: error("Local database is not ready")).writeSetting(key, value)
                settingsMessage = null
            } catch (error: Exception) {
                settingsMessage = "Setting was not saved: ${error.message ?: "storage error"}"
            }
        }
    }
    fun persistSetting(key: String, value: Boolean) {
        scope.launch {
            try {
                (repository ?: error("Local database is not ready")).writeSetting(key, value.toString())
                settingsMessage = null
            } catch (error: Exception) {
                settingsMessage = "Setting was not saved: ${error.message ?: "storage error"}"
            }
        }
    }
    val accentPrimary = when (accentTheme) {
        "OCEAN" -> androidx.compose.ui.graphics.Color(0xFF397D9B)
        "VIOLET" -> androidx.compose.ui.graphics.Color(0xFF7656A6)
        "SUNSET" -> androidx.compose.ui.graphics.Color(0xFFB45D43)
        "EMERALD" -> androidx.compose.ui.graphics.Color(0xFF16856B)
        "ROSE" -> androidx.compose.ui.graphics.Color(0xFFB64F70)
        "AMBER" -> androidx.compose.ui.graphics.Color(0xFF9A6A18)
        "CYAN" -> androidx.compose.ui.graphics.Color(0xFF087E91)
        "INDIGO" -> androidx.compose.ui.graphics.Color(0xFF515FAD)
        else -> androidx.compose.ui.graphics.Color(0xFF426B58)
    }
    val accentPrimaryDark = when (accentTheme) {
        "OCEAN" -> androidx.compose.ui.graphics.Color(0xFF9AD8F0)
        "VIOLET" -> androidx.compose.ui.graphics.Color(0xFFD0B7FF)
        "SUNSET" -> androidx.compose.ui.graphics.Color(0xFFFFB59F)
        "EMERALD" -> androidx.compose.ui.graphics.Color(0xFF8DE0C5)
        "ROSE" -> androidx.compose.ui.graphics.Color(0xFFFFB1C8)
        "AMBER" -> androidx.compose.ui.graphics.Color(0xFFFFD18A)
        "CYAN" -> androidx.compose.ui.graphics.Color(0xFF8DE7F0)
        "INDIGO" -> androidx.compose.ui.graphics.Color(0xFFB9C2FF)
        else -> androidx.compose.ui.graphics.Color(0xFFB7D9C8)
    }
    val accentContainer = when (accentTheme) {
        "OCEAN" -> androidx.compose.ui.graphics.Color(0xFFD9EDF5)
        "VIOLET" -> androidx.compose.ui.graphics.Color(0xFFE9DDF8)
        "SUNSET" -> androidx.compose.ui.graphics.Color(0xFFF8E1D9)
        "EMERALD" -> androidx.compose.ui.graphics.Color(0xFFD7F1E8)
        "ROSE" -> androidx.compose.ui.graphics.Color(0xFFF8E0E8)
        "AMBER" -> androidx.compose.ui.graphics.Color(0xFFF6EBD2)
        "CYAN" -> androidx.compose.ui.graphics.Color(0xFFD8F0F2)
        "INDIGO" -> androidx.compose.ui.graphics.Color(0xFFE1E5FA)
        else -> androidx.compose.ui.graphics.Color(0xFFDCEDE2)
    }
    val accentContainerDark = when (accentTheme) {
        "OCEAN" -> androidx.compose.ui.graphics.Color(0xFF244A5B)
        "VIOLET" -> androidx.compose.ui.graphics.Color(0xFF44345E)
        "SUNSET" -> androidx.compose.ui.graphics.Color(0xFF59382F)
        "EMERALD" -> androidx.compose.ui.graphics.Color(0xFF1D4A3F)
        "ROSE" -> androidx.compose.ui.graphics.Color(0xFF593442)
        "AMBER" -> androidx.compose.ui.graphics.Color(0xFF514126)
        "CYAN" -> androidx.compose.ui.graphics.Color(0xFF1C4850)
        "INDIGO" -> androidx.compose.ui.graphics.Color(0xFF333C68)
        else -> androidx.compose.ui.graphics.Color(0xFF29463A)
    }
    val scheme = if (dark) {
        darkColorScheme(
            primary = accentPrimaryDark,
            onPrimary = androidx.compose.ui.graphics.Color(0xFF17382B),
            primaryContainer = accentContainerDark,
            onPrimaryContainer = androidx.compose.ui.graphics.Color(0xFFF1F7F3),
            secondaryContainer = accentContainerDark.copy(alpha = 0.72f),
            tertiaryContainer = androidx.compose.ui.graphics.Color(0xFF34465A),
            secondary = androidx.compose.ui.graphics.Color(0xFFD2C4A7),
            tertiary = androidx.compose.ui.graphics.Color(0xFFB9C9E8),
            background = androidx.compose.ui.graphics.Color(0xFF101713),
            surface = androidx.compose.ui.graphics.Color(0xFF18211C),
            surfaceVariant = androidx.compose.ui.graphics.Color(0xFF26342C),
            onSurfaceVariant = androidx.compose.ui.graphics.Color(0xFFB8C8BD),
            outline = androidx.compose.ui.graphics.Color(0xFF526257)
        )
    } else {
        lightColorScheme(
            primary = accentPrimary,
            onPrimary = androidx.compose.ui.graphics.Color.White,
            primaryContainer = accentContainer,
            onPrimaryContainer = androidx.compose.ui.graphics.Color(0xFF153B29),
            secondary = androidx.compose.ui.graphics.Color(0xFF826B45),
            tertiary = androidx.compose.ui.graphics.Color(0xFF526A91),
            secondaryContainer = accentContainer.copy(alpha = 0.72f),
            tertiaryContainer = androidx.compose.ui.graphics.Color(0xFFE2E8F2),
            background = androidx.compose.ui.graphics.Color(0xFFF4F3EE),
            surface = androidx.compose.ui.graphics.Color(0xFFFFFEFC),
            surfaceVariant = androidx.compose.ui.graphics.Color(0xFFEAEDE7),
            onSurfaceVariant = androidx.compose.ui.graphics.Color(0xFF5C685F),
            outline = androidx.compose.ui.graphics.Color(0xFFBBC5BC)
        )
    }
    val appShapes = Shapes(
        small = RoundedCornerShape(12.dp),
        medium = RoundedCornerShape(20.dp),
        large = RoundedCornerShape(28.dp)
    )

    val textScale = textSizePercent / 100f

    val appTypography = Typography(
        headlineLarge = TextStyle(
            fontSize = 32.sp * textScale,
            lineHeight = 39.sp * textScale,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = (-0.45).sp
        ),
        headlineMedium = TextStyle(
            fontSize = 27.sp * textScale,
            lineHeight = 34.sp * textScale,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = (-0.3).sp
        ),
        headlineSmall = TextStyle(
            fontSize = 23.sp * textScale,
            lineHeight = 30.sp * textScale,
            fontWeight = FontWeight.SemiBold
        ),
        titleLarge = TextStyle(
            fontSize = 20.sp * textScale,
            lineHeight = 27.sp * textScale,
            fontWeight = FontWeight.SemiBold
        ),
        titleMedium = TextStyle(
            fontSize = 16.sp * textScale,
            lineHeight = 23.sp * textScale,
            fontWeight = FontWeight.SemiBold
        ),
        bodyLarge = TextStyle(fontSize = 16.sp * textScale, lineHeight = 24.sp * textScale),
        bodyMedium = TextStyle(fontSize = 14.sp * textScale, lineHeight = 21.sp * textScale),
        bodySmall = TextStyle(fontSize = 12.sp * textScale, lineHeight = 18.sp * textScale),
        labelLarge = TextStyle(fontSize = 13.sp * textScale, lineHeight = 18.sp * textScale, fontWeight = FontWeight.Medium)
    )

    MaterialTheme(colorScheme = scheme, typography = appTypography, shapes = appShapes) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            BoxWithConstraints {
                // Material adaptive breakpoints for compact phones, medium tablets/foldables and expanded layouts.
                val compactWindow = maxWidth < 600.dp
                val mediumWindow = maxWidth >= 600.dp && maxWidth < 840.dp
                val expandedWindow = maxWidth >= 840.dp
                val useNavigationRail = !compactWindow
                val contentHorizontalPadding = when {
                    expandedWindow -> 32.dp
                    mediumWindow -> 24.dp
                    else -> 20.dp
                }
                val wide = expandedWindow
                if (!vaultUnlocked && (vaultConfigured || vaultSetupRequested)) {
                    VaultGate(
                        configured = vaultConfigured,
                        hasRecoveryCredential = recoveryConfigured,
                        busy = vaultBusy,
                        message = vaultMessage ?: storageMessage,
                        biometricAvailable = biometricAvailable,
                        biometricEnrolled = biometricEnabled,
                        onBiometricUnlock = {
                            onBiometricUnlock { masterKey, error ->
                                if (masterKey == null) {
                                    vaultMessage = error ?: "Biometric unlock failed. Use your passphrase."
                                } else {
                                    scope.launch {
                                        vaultBusy = true
                                        try {
                                            val repo = repository ?: error("Local database is not ready")
                                            repo.unlockWithPlatformMasterKey(masterKey)
                                            loadPrivateData(repo)
                                            vaultUnlocked = true
                                            vaultMessage = null
                                        } catch (failure: Exception) {
                                            masterKey.fill(0)
                                            repository?.lockVault()
                                            vaultUnlocked = false
                                            vaultMessage = failure.message ?: "Biometric unlock failed. Use your passphrase."
                                        } finally { vaultBusy = false }
                                    }
                                }
                            }
                        },
                        onSubmit = { passphrase -> unlockOrCreateVault(passphrase, !vaultConfigured) },
                        onCancelSetup = {
                            vaultSetupRequested = false
                            vaultUnlocked = true
                            vaultMessage = null
                        },
                        onRecoverySubmit = { recoveryKey ->
                            scope.launch {
                                vaultBusy = true
                                try {
                                    val repo = repository ?: error("Local database is not ready")
                                    repo.unlockWithRecoveryCredential(recoveryKey)
                                    loadPrivateData(repo)
                                    vaultUnlocked = true
                                    vaultMessage = null
                                } catch (failure: Exception) {
                                    recoveryKey.fill('\u0000')
                                    repository?.lockVault()
                                    vaultUnlocked = false
                                    vaultMessage = failure.message ?: "Recovery key was rejected."
                                } finally { vaultBusy = false }
                            }
                        }
                    )
                } else {
                Row(Modifier.fillMaxSize()) {
                    if (useNavigationRail) {
                        NavigationRail(containerColor = MaterialTheme.colorScheme.surface) {
                            Spacer(Modifier.height(12.dp))
                            NavigationRailItem(selected = dashboardOpen && !showSettings, onClick = { showSettings = false; moreMenuOpen = false; dashboardOpen = true }, icon = { Text("⌂") }, label = { Text("Home") }, alwaysShowLabel = false)
                            Text("L", style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(16.dp))
                            NavigationRailItem(selected = !dashboardOpen && !showSettings && selected == LifelogFeature.JOURNAL, onClick = { showSettings = false; moreMenuOpen = false; dashboardOpen = false; selected = LifelogFeature.JOURNAL }, icon = { Text("✎") }, label = { Text("Journal") }, alwaysShowLabel = false)
                            NavigationRailItem(selected = !dashboardOpen && !showSettings && selected == LifelogFeature.MEMORIES, onClick = { showSettings = false; moreMenuOpen = false; dashboardOpen = false; selected = LifelogFeature.MEMORIES }, icon = { Text("▧") }, label = { Text("Memories") }, alwaysShowLabel = false)
                            NavigationRailItem(selected = !dashboardOpen && !showSettings && selected == LifelogFeature.MOOD, onClick = { showSettings = false; moreMenuOpen = false; dashboardOpen = false; selected = LifelogFeature.MOOD }, icon = { Text("♥") }, label = { Text("Mood") }, alwaysShowLabel = false)
                            NavigationRailItem(selected = !dashboardOpen && !showSettings && selected == LifelogFeature.TIMELINE, onClick = { showSettings = false; moreMenuOpen = false; dashboardOpen = false; selected = LifelogFeature.TIMELINE }, icon = { Text("◷") }, label = { Text("Timeline") }, alwaysShowLabel = false)
                            NavigationRailItem(selected = !dashboardOpen && !showSettings && selected == LifelogFeature.INSIGHTS, onClick = { showSettings = false; moreMenuOpen = false; dashboardOpen = false; selected = LifelogFeature.INSIGHTS }, icon = { Text("▥") }, label = { Text("Insights") }, alwaysShowLabel = false)
                            NavigationRailItem(selected = moreMenuOpen, onClick = { moreMenuOpen = true }, icon = { Text("☰") }, label = { Text("More") }, alwaysShowLabel = false)
                            Spacer(Modifier.weight(1f))
                            NavigationRailItem(selected = showSettings, onClick = { moreMenuOpen = false; showSettings = true }, icon = { Text("⚙") }, label = { Text("Settings") }, alwaysShowLabel = false)
                        }
                    }
                    Column(Modifier.weight(1f).fillMaxHeight()) {
                        Row(
                            Modifier.fillMaxWidth()
                                .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.96f))
                                .padding(horizontal = contentHorizontalPadding, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            val brandScale by animateFloatAsState(
                                targetValue = if (motionEnabled && showSettings) 0.96f else 1f,
                                animationSpec = if (motionEnabled) spring(
                                    dampingRatio = Spring.DampingRatioNoBouncy,
                                    stiffness = Spring.StiffnessMediumLow
                                ) else snap(),
                                label = "brand-mark-scale"
                            )
                            Surface(
                                modifier = Modifier.size(46.dp).clickable { showSettings = false; moreMenuOpen = false; dashboardOpen = true }.graphicsLayer {
                                    scaleX = brandScale
                                    scaleY = brandScale
                                },
                                shape = RoundedCornerShape(17.dp),
                                color = MaterialTheme.colorScheme.primaryContainer,
                                shadowElevation = 5.dp
                            ) {
                                Box(
                                    modifier = Modifier.background(
                                        Brush.linearGradient(
                                            listOf(
                                                MaterialTheme.colorScheme.primary,
                                                MaterialTheme.colorScheme.tertiary,
                                                MaterialTheme.colorScheme.primaryContainer
                                            )
                                        ),
                                        RoundedCornerShape(17.dp)
                                    ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text("L", style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.onPrimary, fontWeight = FontWeight.Bold)
                                    Text("✦", modifier = Modifier.align(Alignment.TopEnd).padding(5.dp), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onPrimary)
                                }
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    if (showSettings) "PERSONALIZE YOUR SPACE" else "YOUR PERSONAL SPACE",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Text(if (showSettings) "Settings" else "LIFELOG", style = MaterialTheme.typography.titleLarge)
                                Text(
                                    if (repository == null) "Preparing your private space…" else if (vaultConfigured) "Encrypted on this device" else "Private local storage",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(onClick = { dark = !dark; persistSetting("appearance.dark", dark) }) {
                                Text(if (dark) "☀" else "☾", style = MaterialTheme.typography.titleLarge)
                            }
                            if (vaultConfigured) IconButton(onClick = {
                                repository?.lockVault()
                                vaultUnlocked = false
                                entries.clear()
                                featureRecords.clear()
                                editing = null
                                featureEditor = null
                                editorOpen = false
                                featureEditorOpen = false
                            }) { Text("🔒", style = MaterialTheme.typography.titleMedium) }
                            if (!wide) {
                                IconButton(onClick = { showSettings = !showSettings }) {
                                    Text(if (showSettings) "×" else "⚙", style = MaterialTheme.typography.titleLarge)
                                }
                            }
                        }
                        Box(Modifier.weight(1f).fillMaxWidth()) {
                        if (showSettings) CompositionLocalProvider(LocalLifelogMotion provides motionEnabled) {
                            SettingsScreen(
                            motionEnabled, { enabled -> motionEnabled = enabled; persistSetting("appearance.motion", enabled) },
                            compact, { compact = it; persistSetting("appearance.compact", it) },
                            textSizePercent, { value -> textSizePercent = value; persistTextSetting("accessibility.textSizePercent", value.toString()) },
                            accentTheme, { choice -> accentTheme = choice; persistTextSetting("appearance.accent", choice) },
                            autoLockMinutes, { minutes -> autoLockMinutes = minutes; repository?.setAutoLockTimeoutMinutes(minutes); persistTextSetting("security.autoLockMinutes", minutes.toString()) },
                            ocrEnabled, { enabled -> ocrEnabled = enabled; persistSetting("ocr.enabled", enabled) },
                            ocrAvailable, urduOcrModelControlsEnabled, urduOcrModelInstalled, onDownloadOcrModel, onDeleteOcrModel,
                            settingsMessage,
                            demoDataStatus = demoDataStatus,
                            demoDataEnabled = !vaultConfigured || vaultUnlocked,
                            onLoadDemoData = {
                                val activeRepository = repository
                                if (activeRepository == null || (vaultConfigured && !vaultUnlocked)) {
                                    demoDataStatus = "Unlock the vault before changing sample data."
                                } else scope.launch {
                                    try {
                                        val existingIds = activeRepository.listEntries().mapTo(mutableSetOf()) { it.id }
                                        val additions = DemoData.moodEntries().filterNot { it.id in existingIds }
                                        additions.forEach { activeRepository.saveEntry(it) }
                                        entries.clear()
                                        entries.addAll(activeRepository.listEntries())
                                        demoDataStatus = if (additions.isEmpty()) "Sample data is already loaded." else "Added ${additions.size} sample journal entries. They are labelled SAMPLE."
                                    } catch (error: Exception) {
                                        demoDataStatus = "Sample data could not be loaded: ${error.message ?: "storage error"}"
                                    }
                                }
                            },
                            onRemoveDemoData = {
                                val activeRepository = repository
                                if (activeRepository == null || (vaultConfigured && !vaultUnlocked)) {
                                    demoDataStatus = "Unlock the vault before changing sample data."
                                } else scope.launch {
                                    try {
                                        val samples = activeRepository.listEntries().filter(DemoData::isSampleEntry)
                                        samples.forEach { activeRepository.deleteEntry(it.id) }
                                        entries.clear()
                                        entries.addAll(activeRepository.listEntries())
                                        demoDataStatus = "Removed ${samples.size} sample journal entries. Your other records were not changed."
                                    } catch (error: Exception) {
                                        demoDataStatus = "Sample data could not be removed: ${error.message ?: "storage error"}"
                                    }
                                }
                            },
                            onOpenSyncCenter = { syncCenterOpen = true },
                            onOpenSyncOptions = { syncOptionsOpen = true },
                            vaultConfigured = vaultConfigured,
                            onChangeVaultPassphrase = {
                                if (vaultConfigured) changePassphraseOpen = true
                                else {
                                    vaultSetupRequested = true
                                    vaultUnlocked = false
                                }
                            },
                            hasRecoveryCredential = repository?.hasRecoveryCredential == true,
                            recoveryCredentialDisplay = recoveryCredentialDisplay,
                            onCreateRecoveryCredential = {
                                val activeVault = repository
                                if (activeVault == null || !vaultUnlocked) {
                                    settingsMessage = "Unlock the vault before creating a recovery key."
                                } else {
                                    scope.launch {
                                        try {
                                            recoveryCredentialDisplay = activeVault.createRecoveryCredential()
                                            recoveryConfigured = true
                                            settingsMessage = null
                                        } catch (error: Exception) {
                                            settingsMessage = "Recovery key could not be created: ${error.message ?: "storage error"}"
                                        }
                                    }
                                }
                            },
                            onDismissRecoveryCredential = { recoveryCredentialDisplay = null },
                            onRemoveRecoveryCredential = {
                                val activeVault = repository
                                if (activeVault == null || !vaultUnlocked) {
                                    settingsMessage = "Unlock the vault before removing its recovery key."
                                } else {
                                    scope.launch {
                                        try {
                                            activeVault.removeRecoveryCredential()
                                            recoveryConfigured = false
                                            recoveryCredentialDisplay = null
                                            settingsMessage = "Recovery key removed from this device. Your vault passphrase still works."
                                        } catch (error: Exception) {
                                            settingsMessage = "Recovery key could not be removed: ${error.message ?: "storage error"}"
                                        }
                                    }
                                }
                            },
                            vaultIntegrityReport = vaultIntegrityReport,
                            vaultIntegrityBusy = vaultIntegrityBusy,
                            onRunVaultIntegrityAudit = {
                                val activeVault = repository
                                if (activeVault == null || !vaultUnlocked) {
                                    settingsMessage = "Unlock the vault before checking record integrity."
                                } else if (!vaultIntegrityBusy) {
                                    vaultIntegrityBusy = true
                                    scope.launch {
                                        try {
                                            vaultIntegrityReport = activeVault.verifyVaultIntegrity()
                                            settingsMessage = null
                                        } catch (error: Exception) {
                                            settingsMessage = "Vault integrity audit failed: ${error.message ?: "storage error"}"
                                        } finally {
                                            vaultIntegrityBusy = false
                                        }
                                    }
                                }
                            },
                            backupStatus = backupStatus,
                            attachmentStorageStatus = attachmentStorageStatus,
                            attachmentStorageAvailable = vaultUnlocked,
                            attachmentLibraryAvailable = attachmentLibrarySupported && vaultUnlocked,
                            attachmentLibraryLoading = attachmentLibraryLoading,
                            onManageAttachmentStorage = {
                                val activeVault = repository
                                if (activeVault == null || !vaultUnlocked) {
                                    attachmentStorageStatus = "Unlock the vault to inspect and repair encrypted attachments."
                                } else {
                                    onManageAttachmentStorage(activeVault) { report -> attachmentStorageStatus = report }
                                }
                            },
                            onOpenAttachmentLibrary = {
                                val activeVault = repository
                                if (activeVault == null || !vaultUnlocked) {
                                    attachmentStorageStatus = "Unlock the vault to browse encrypted attachments."
                                } else if (!attachmentLibraryLoading) {
                                    attachmentLibraryLoading = true
                                    onLoadAttachmentLibrary(activeVault) { items ->
                                        attachmentLibraryLoading = false
                                        if (vaultUnlocked && repository === activeVault) {
                                            attachmentLibraryItems = items
                                            attachmentLibraryOpen = true
                                        } else {
                                            attachmentLibraryItems = emptyList()
                                            attachmentLibraryOpen = false
                                        }
                                    }
                                }
                            },
                            onExportBackup = { backupDialogMode = "export" },
                            onImportBackup = { backupDialogMode = "import" },
                            onVerifyBackup = { backupDialogMode = "verify" },
                            biometricAvailable = biometricAvailable,
                            biometricEnrolled = biometricEnabled,
                            reminderSupported = reminderSupported,
                            notificationPermissionGranted = notificationPermissionGranted,
                            onRequestNotificationPermission = onRequestNotificationPermission,
                            onOpenNotificationSettings = onOpenNotificationSettings,
                            onTestDailyReminder = onTestDailyReminder,
                            dailyReminderEnabled = dailyReminderEnabled,
                            onDailyReminderEnabledChange = { enabled ->
                                dailyReminderEnabled = enabled
                                persistSetting("reminder.daily.enabled", enabled)
                                onConfigureDailyReminder(enabled, dailyReminderTime)
                            },
                            dailyReminderTime = dailyReminderTime,
                            screenProtectionEnabled = screenProtectionEnabled,
                            onScreenProtectionChange = { enabled ->
                                screenProtectionEnabled = enabled
                                onSetScreenProtection(enabled)
                                persistSetting("privacy.screenProtection", enabled)
                            },
                            onDailyReminderTimeChange = { time ->
                                dailyReminderTime = time
                                persistTextSetting("reminder.daily.time", time)
                                onConfigureDailyReminder(dailyReminderEnabled, time)
                            },
                            onEnableBiometric = {
                                try {
                                    val key = (repository ?: error("Vault is unavailable")).copyMasterKeyForBiometricEnrollment()
                                    onEnableBiometric(key) { success, error ->
                                        biometricEnabled = success
                                        settingsMessage = error ?: if (success) "Biometric unlock enabled. Your vault passphrase remains the recovery method." else "Could not enable biometric unlock."
                                    }
                                } catch (error: Exception) {
                                    settingsMessage = error.message ?: "Could not prepare biometric enrollment."
                                }
                            },
                            onDisableBiometric = {
                                onDisableBiometric()
                                biometricEnabled = false
                                settingsMessage = "Biometric unlock disabled. Your vault passphrase is unchanged."
                            }
                        )
                        } else if (moreMenuOpen) {
                            MoreWorkspaceScreen(
                                wide = wide,
                                onOpenFeature = { feature ->
                                    selected = feature
                                    dashboardOpen = false
                                    showSettings = false
                                    moreMenuOpen = false
                                },
                                onSyncBackup = {
                                    moreMenuOpen = false
                                    syncCenterOpen = true
                                },
                                onSettings = {
                                    moreMenuOpen = false
                                    showSettings = true
                                }
                            )
                        } else if (dashboardOpen) {
                            DashboardScreen(entries.toList(), featureRecords.toList(), wide, motionEnabled,
                                onOpenJournal = { dashboardOpen = false; selected = LifelogFeature.JOURNAL },
                                onCreateEntry = { dashboardOpen = false; selected = LifelogFeature.JOURNAL; editing = null; ocrDraftText = ""; editorOpen = true },
                                onOpenFeature = { feature -> dashboardOpen = false; selected = feature }
                            )
                        } else AnimatedContent(
                            targetState = selected,
                            transitionSpec = {
                                if (motionEnabled) fadeIn(tween(180)) togetherWith fadeOut(tween(120))
                                else EnterTransition.None togetherWith ExitTransition.None
                            },
                            label = "workspace-screen-transition"
                        ) { destination -> when (destination) {
                            LifelogFeature.JOURNAL -> JournalScreen(entries, search, { search = it }, journalSavedOnly, { value -> journalSavedOnly = value; persistSetting("journal.savedOnly", value) }, journalMoodFilter, { value -> journalMoodFilter = value; persistTextSetting("journal.moodFilter", value) }, journalSortOrder, { value -> journalSortOrder = value; persistTextSetting("journal.sortOrder", value) }, { editing = null; ocrDraftText = ""; editorOpen = true }, { entry -> editing = entry; ocrDraftText = ""; editorOpen = true }, { id -> scope.launch { try { val repo = repository ?: error("Local database is not ready"); onDeleteAttachments(repo, id) { scope.launch { try { repo.deleteEntry(id); entries.removeAll { it.id == id }; attachmentItems.remove(id); attachmentExpanded.remove(id); storageMessage = null } catch (error: Exception) { storageMessage = "Delete failed: ${error.message ?: "storage error"}" } } } } catch (error: Exception) { storageMessage = "Delete failed: ${error.message ?: "storage error"}" } } }, { id -> scope.launch { try { val repo = repository ?: error("Local database is not ready"); val index = entries.indexOfFirst { it.id == id }; if (index >= 0) { val updated = entries[index].copy(isFavorite = !entries[index].isFavorite); repo.saveEntry(updated); entries[index] = updated }; storageMessage = null } catch (error: Exception) { storageMessage = "Favorite update failed: ${error.message ?: "storage error"}" } } }, wide, compact, storageMessage, ocrAvailable && ocrEnabled, urduOcrModelControlsEnabled, ocrStatus, ocrBusy, ocrScript, onOcrScriptChange, onStartOcr, onStartOcrCamera, { entryId, mimeType -> if (!vaultConfigured) storageMessage = "Enable the encrypted vault to add attachments." else repository?.let { activeRepository -> onPickAttachment(activeRepository, entryId, mimeType) { onLoadAttachments(activeRepository, entryId) { loaded -> attachmentItems[entryId] = loaded; attachmentExpanded[entryId] = true } } } }, { entryId -> if (!vaultConfigured) storageMessage = "Enable the encrypted vault to record voice notes." else repository?.let { activeRepository -> onRecordVoice(activeRepository, entryId) { onLoadAttachments(activeRepository, entryId) { loaded -> attachmentItems[entryId] = loaded; attachmentExpanded[entryId] = true } } } }, { entryId -> if (!vaultConfigured) storageMessage = "Enable the encrypted vault to capture videos." else repository?.let { activeRepository -> onCaptureVideo(activeRepository, entryId) { onLoadAttachments(activeRepository, entryId) { loaded -> attachmentItems[entryId] = loaded; attachmentExpanded[entryId] = true } } } }, attachmentItems, attachmentExpanded, { entryId -> repository?.let { activeRepository -> onLoadAttachments(activeRepository, entryId) { loaded -> attachmentItems[entryId] = loaded; attachmentExpanded[entryId] = true } } }, { entryId, attachmentId -> repository?.let { activeRepository -> onDeleteAttachment(activeRepository, entryId, attachmentId) { onLoadAttachments(activeRepository, entryId) { loaded -> attachmentItems[entryId] = loaded } } } }, { entryId -> if (attachmentExpanded[entryId] == true) { attachmentExpanded[entryId] = false } else { attachmentExpanded[entryId] = true; repository?.let { activeRepository -> onLoadAttachments(activeRepository, entryId) { loaded -> attachmentItems[entryId] = loaded } } } }, { entryId, attachmentId -> repository?.let { activeRepository -> onPreviewAttachment(activeRepository, entryId, attachmentId) } })
                            LifelogFeature.INSIGHTS -> InsightsScreen(entries.toList(), featureRecords.toList())
                            else -> FeatureScreen(
                                selected, entries.toList(), featureRecords,
                                workspaceSorts[selected.name] ?: "newest",
                                { value ->
                                    val safeValue = value.takeIf { it in setOf("newest", "oldest", "due") } ?: "newest"
                                    workspaceSorts = workspaceSorts + (selected.name to safeValue)
                                    persistTextSetting("workspace.sort.${selected.name}", safeValue)
                                },
                                workspaceGoalFilters[selected.name] ?: "all",
                                { value ->
                                    val safeValue = value.takeIf { it in setOf("all", "active", "completed", "overdue") } ?: "all"
                                    workspaceGoalFilters = workspaceGoalFilters + (selected.name to safeValue)
                                    persistTextSetting("workspace.goalFilter.${selected.name}", safeValue)
                                },
                                { selected = LifelogFeature.JOURNAL },
                                { featureEditor = null; featureEditorOpen = true },
                                { record -> featureEditor = record; featureEditorOpen = true },
                                { id ->
                                    val activeRepository = repository
                                    if (activeRepository == null) {
                                        storageMessage = "Local database is not ready"
                                    } else {
                                        val deleteRecord: () -> Unit = {
                                            scope.launch {
                                                try {
                                                    activeRepository.deleteFeatureRecord(id)
                                                    onSyncHabitReminder(null, id)
                                                    onSyncTaskReminder(null, id)
                                                    featureRecords.removeAll { it.id == id }
                                                    attachmentItems.remove(id)
                                                    attachmentExpanded.remove(id)
                                                    storageMessage = null
                                                } catch (error: Exception) {
                                                    storageMessage = "Delete failed: ${error.message ?: "storage error"}"
                                                }
                                            }
                                        }
                                        if (selected == LifelogFeature.BOOKMARKS && vaultConfigured) {
                                            onDeleteAttachments(activeRepository, id, deleteRecord)
                                        } else {
                                            deleteRecord()
                                        }
                                    }
                                },
                                { updated -> scope.launch {
                                    try {
                                        (repository ?: error("Local database is not ready")).saveFeatureRecord(updated)
                                        onSyncHabitReminder(updated, null)
                                        onSyncTaskReminder(updated, null)
                                        val index = featureRecords.indexOfFirst { it.id == updated.id }
                                        if (index >= 0) featureRecords[index] = updated
                                        storageMessage = null
                                    } catch (error: Exception) { storageMessage = "Update failed: ${error.message ?: "storage error"}" }
                                } },
                                { habit -> scope.launch {
                                    try {
                                        val repo = repository ?: error("Local database is not ready")
                                        val today = Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault()).date.toString()
                                        val checkInId = "habit-checkin-${habit.id}-$today"
                                        if (featureRecords.none { it.id == checkInId }) {
                                            val checkIn = FeatureRecord(
                                                id = checkInId,
                                                feature = LifelogFeature.GOALS,
                                                title = "Habit check-in: ${habit.title}",
                                                createdAt = Clock.System.now(),
                                                targetDate = today,
                                                status = "DONE",
                                                tags = listOf("habit-checkin:${habit.id}")
                                            )
                                            repo.saveFeatureRecord(checkIn)
                                            featureRecords.add(checkIn)
                                        }
                                        storageMessage = null
                                    } catch (error: Exception) { storageMessage = "Habit check-in failed: ${error.message ?: "storage error"}" }
                                } },
                                attachmentItems.toMap(),
                                { recordId, mimeType ->
                                    if (!vaultConfigured || !vaultUnlocked) storageMessage = "Configure and unlock the encrypted vault before adding bookmark files."
                                    else repository?.let { activeRepository ->
                                        onPickAttachment(activeRepository, recordId, mimeType) {
                                            onLoadAttachments(activeRepository, recordId) { loaded ->
                                                attachmentItems[recordId] = loaded
                                                scope.launch {
                                                    val refreshed = activeRepository.listFeatureRecords(LifelogFeature.BOOKMARKS).firstOrNull { it.id == recordId }
                                                    val index = featureRecords.indexOfFirst { it.id == recordId }
                                                    if (refreshed != null && index >= 0) featureRecords[index] = refreshed
                                                }
                                            }
                                        }
                                    }
                                },
                                { recordId ->
                                    repository?.let { activeRepository ->
                                        onLoadAttachments(activeRepository, recordId) { loaded ->
                                                attachmentItems[recordId] = loaded
                                                scope.launch {
                                                    val refreshed = activeRepository.listFeatureRecords(LifelogFeature.BOOKMARKS).firstOrNull { it.id == recordId }
                                                    val index = featureRecords.indexOfFirst { it.id == recordId }
                                                    if (refreshed != null && index >= 0) featureRecords[index] = refreshed
                                                }
                                            }
                                    }
                                },
                                { recordId, attachmentId ->
                                    repository?.let { activeRepository ->
                                        onDeleteAttachment(activeRepository, recordId, attachmentId) {
                                            onLoadAttachments(activeRepository, recordId) { loaded ->
                                                attachmentItems[recordId] = loaded
                                                scope.launch {
                                                    val refreshed = activeRepository.listFeatureRecords(LifelogFeature.BOOKMARKS).firstOrNull { it.id == recordId }
                                                    val index = featureRecords.indexOfFirst { it.id == recordId }
                                                    if (refreshed != null && index >= 0) featureRecords[index] = refreshed
                                                }
                                            }
                                        }
                                    }
                                },
                                { recordId, attachmentId ->
                                    repository?.let { activeRepository -> onPreviewAttachment(activeRepository, recordId, attachmentId) }
                                }
                            )
                        }
                        }
                    }
                        if (!useNavigationRail) NavigationBar(
                            containerColor = MaterialTheme.colorScheme.surface,
                            contentColor = MaterialTheme.colorScheme.onSurface,
                            tonalElevation = 6.dp
                        ) {
                            NavigationBarItem(
                                selected = dashboardOpen && !showSettings,
                                onClick = { showSettings = false; moreMenuOpen = false; dashboardOpen = true },
                                icon = { Text("⌂", style = MaterialTheme.typography.titleLarge) },
                                label = { Text("Home", style = MaterialTheme.typography.labelSmall) },
                                alwaysShowLabel = true
                            )
                            val nav = listOf(
                                Triple("Home", "⌂", LifelogFeature.JOURNAL),
                                Triple("Journal", "✎", LifelogFeature.JOURNAL),
                                Triple("Goals", "◎", LifelogFeature.GOALS),
                                Triple("Mood", "♡", LifelogFeature.MOOD)
                            )
                            nav.drop(1).forEach { (label, symbol, feature) ->
                                val iconScale by animateFloatAsState(
                                    targetValue = if (motionEnabled && !showSettings && !dashboardOpen && selected == feature) 1.10f else 1f,
                                    animationSpec = if (motionEnabled) spring(
                                        dampingRatio = Spring.DampingRatioNoBouncy,
                                        stiffness = Spring.StiffnessMediumLow
                                    ) else snap(),
                                    label = "bottom-nav-icon-$label"
                                )
                                NavigationBarItem(
                                    selected = !showSettings && !dashboardOpen && selected == feature,
                                    onClick = { showSettings = false; moreMenuOpen = false; dashboardOpen = false; selected = feature },
                                    icon = {
                                        Text(symbol, style = MaterialTheme.typography.titleLarge, modifier = Modifier.graphicsLayer {
                                            scaleX = iconScale
                                            scaleY = iconScale
                                        })
                                    },
                                    label = { Text(label, style = MaterialTheme.typography.labelSmall) },
                                    alwaysShowLabel = true
                                )
                            }
                            NavigationBarItem(
                                selected = !dashboardOpen && (showSettings || selected !in nav.drop(1).map { it.third }),
                                onClick = { moreMenuOpen = true },
                                icon = { Text("•••", style = MaterialTheme.typography.titleMedium) },
                                label = { Text("More", style = MaterialTheme.typography.labelSmall) },
                                alwaysShowLabel = true
                            )
                        }
                    }
                }
                }
            }
        }
    }
    if (featureEditorOpen) FeatureRecordDialog(
        feature = selected,
        initial = featureEditor,
        onDismiss = { featureEditorOpen = false; featureEditor = null },
        onSave = { title, body, targetDate, status, tags ->
            scope.launch {
                try {
                    val repo = repository ?: error("Local database is not ready")
                    val previous = featureEditor
                    val now = Clock.System.now()
                    val record = FeatureRecord(
                        id = previous?.id ?: "feature-${now.toEpochMilliseconds()}-${featureRecords.size}",
                        feature = selected, title = title, body = body,
                        createdAt = previous?.createdAt ?: now,
                        targetDate = targetDate.ifBlank { null }, status = status,
                        tags = tags.split(',').map { it.trim() }.filter { it.isNotEmpty() }.distinct().take(30)
                    )
                    repo.saveFeatureRecord(record)
                    onSyncHabitReminder(record, null)
                    onSyncTaskReminder(record, null)
                    val index = featureRecords.indexOfFirst { it.id == record.id }
                    if (index >= 0) featureRecords[index] = record else featureRecords.add(0, record)
                    featureEditorOpen = false
                    featureEditor = null
                    storageMessage = null
                } catch (error: Exception) { storageMessage = "Save failed: ${error.message ?: "storage error"}" }
            }
        }
    )
    if (ocrStatus.isNotBlank()) OcrResultDialog(
        text = ocrText, status = ocrStatus, busy = ocrBusy,
        onDismiss = onClearOcr,
        onUseText = { recognized -> ocrDraftText = recognized; editing = null; editorOpen = true; onClearOcr() }
    )
    if (changePassphraseOpen) ChangeVaultPassphraseDialog(
        busy = vaultBusy,
        message = vaultMessage,
        onDismiss = { if (!vaultBusy) changePassphraseOpen = false },
        onSubmit = { current, replacement ->
            scope.launch {
                vaultBusy = true
                vaultMessage = null
                try {
                    (repository ?: error("Local database is not ready"))
                        .changePassphrase(current, replacement)
                    vaultMessage = "Vault passphrase changed successfully."
                    changePassphraseOpen = false
                } catch (error: Exception) {
                    current.fill('\u0000')
                    replacement.fill('\u0000')
                    vaultMessage = error.message ?: "Passphrase change failed."
                } finally {
                    vaultBusy = false
                }
            }
        }
    )
    if (attachmentLibraryOpen) {
        AttachmentLibraryDialog(
            items = attachmentLibraryItems,
            onDismiss = { attachmentLibraryOpen = false },
            onPreview = { item ->
                repository?.let { onPreviewAttachment(it, item.diaryEntryId, item.attachment.id) }
            },
            onDelete = { item ->
                val activeVault = repository
                if (activeVault != null && vaultUnlocked) {
                    onDeleteAttachment(activeVault, item.diaryEntryId, item.attachment.id) {
                        attachmentLibraryItems = attachmentLibraryItems.filterNot { it.attachment.id == item.attachment.id }
                        attachmentItems[item.diaryEntryId] = attachmentItems[item.diaryEntryId].orEmpty().filterNot { it.id == item.attachment.id }
                    }
                }
            }
        )
    }
    if (backupDialogMode != null) BackupPassphraseDialog(
        mode = backupDialogMode ?: "export",
        busy = vaultBusy,
        message = backupStatus.takeIf { it.isNotBlank() },
        onDismiss = { if (!vaultBusy) backupDialogMode = null },
        onSubmit = { passphrase ->
            val repo = repository
            if (backupDialogMode == "verify") {
                backupDialogMode = null
                onVerifyBackup(passphrase)
            } else if (repo == null) {
                passphrase.fill(Char.MIN_VALUE)
                vaultMessage = "Local database is not ready."
            } else if (backupDialogMode == "export") {
                backupDialogMode = null
                onExportBackup(repo, passphrase)
            } else {
                backupDialogMode = null
                onImportBackup(repo, passphrase)
            }
        }
    )
    if (syncOptionsOpen) SyncOptionsDialog(
        saved = syncOptions,
        onSave = { key, value -> persistSyncOption(key, value) },
        onDismiss = { syncOptionsOpen = false }
    )
    if (syncCenterOpen) SyncCenterDialog(
        invitePayload = pairingInvitePayload,
        scannedPayload = scannedPairingPayload,
        qrMatrix = pairingQrMatrix,
        qrSize = pairingQrSize,
        onCreateInvite = onCreatePairingInvite,
        onScanQr = onScanPairingQr,
        nearbyPeers = nearbyPeers,
        lanStatus = lanStatus,
        trustedDevices = trustedDevices,
        onForgetTrustedDevice = onForgetTrustedDevice,
        onDiscoverPeers = onDiscoverPeers,
        onStartLanVisibility = onStartLanVisibility,
        onStopLanVisibility = onStopLanVisibility,
        pendingPeerFingerprint = pendingPeerFingerprint,
        secureSyncStatus = secureSyncStatus,
        onStartSecureListener = onStartSecureListener,
        onConnectSecurePeer = onConnectSecurePeer,
        onApproveSecureSync = { send ->
            val activeRepository = repository
            if (activeRepository != null) onApproveSecureSync(activeRepository, send)
        },
        onRejectSecurePeer = onRejectSecurePeer,
        onDismiss = { syncCenterOpen = false }
    )
    if (editorOpen) EntryEditorDialog(
        initial = editing,
        initialBody = ocrDraftText,
        onDismiss = { editorOpen = false; editing = null; ocrDraftText = "" },
        onSave = { draft ->
            scope.launch {
                try {
                    val repo = repository ?: error("Local database is not ready")
                    val now = Clock.System.now()
                    val previous = editing
                    val entry = DiaryEntry(
                        id = previous?.id ?: "entry-${now.toEpochMilliseconds()}-${entries.size}",
                        title = draft.normalizedTitle.ifBlank { "Untitled memory" },
                        body = draft.normalizedBody,
                        createdAt = previous?.createdAt ?: now,
                        mood = draft.mood,
                        tags = draft.tags,
                        isFavorite = previous?.isFavorite ?: false
                    )
                    repo.saveEntry(entry)
                    if (previous == null) entries.add(0, entry) else {
                        val index = entries.indexOfFirst { it.id == entry.id }
                        if (index >= 0) entries[index] = entry
                    }
                    storageMessage = null
                    editorOpen = false
                    editing = null
                    ocrDraftText = ""
                } catch (error: Exception) {
                    storageMessage = "Save failed: ${error.message ?: "storage error"}"
                }
            }
        }
    )
}

@Composable
private fun JournalScreen(
    entries: List<DiaryEntry>, search: String, onSearch: (String) -> Unit,
    showSavedOnly: Boolean, onSavedOnlyChange: (Boolean) -> Unit,
    moodFilter: String, onMoodFilterChange: (String) -> Unit,
    sortOrder: String, onSortOrderChange: (String) -> Unit,
    onCreate: () -> Unit,
    onEdit: (DiaryEntry) -> Unit, onDelete: (String) -> Unit, onFavorite: (String) -> Unit,
    wide: Boolean, compact: Boolean, storageMessage: String?,
    ocrAvailable: Boolean, urduOcrModelControlsEnabled: Boolean,
    ocrStatus: String, ocrBusy: Boolean,
    ocrScript: String, onOcrScriptChange: (String) -> Unit,
    onStartOcr: (String) -> Unit, onStartOcrCamera: (String) -> Unit,
    onAddAttachment: (String, String) -> Unit,
    onRecordVoice: (String) -> Unit,
    onCaptureVideo: (String) -> Unit,
    attachments: Map<String, List<DiaryAttachmentItem>>,
    attachmentExpanded: Map<String, Boolean>,
    onLoadAttachments: (String) -> Unit,
    onDeleteAttachment: (String, String) -> Unit,
    onToggleAttachments: (String) -> Unit,
    onPreviewAttachment: (String, String) -> Unit
) {
    val motionEnabled = LocalLifelogMotion.current
    val filtered = JournalFilter.apply(entries, search, showSavedOnly, moodFilter, sortOrder)
    val now = Clock.System.now()
    val recentCutoff = now.epochSeconds - 7L * 24L * 60L * 60L
    val recentCount = entries.count { it.createdAt.epochSeconds >= recentCutoff }
    val savedCount = entries.count { it.isFavorite }
    LazyColumn(contentPadding = PaddingValues(horizontal = if (wide) 32.dp else 20.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(if (compact) 8.dp else 14.dp)) {
        item {
            Card(
                shape = RoundedCornerShape(28.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                modifier = Modifier.fillMaxWidth().animateContentSize(
                    animationSpec = if (motionEnabled) spring(
                dampingRatio = Spring.DampingRatioNoBouncy,
                stiffness = Spring.StiffnessMediumLow
            ) else snap()
                )
            ) {
                Column(Modifier.padding(if (wide) 28.dp else 22.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.72f)
                    ) {
                        Text(
                            "PRIVATE BY DESIGN  ·  WORKS OFFLINE",
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Text("Your journal, your story", style = MaterialTheme.typography.headlineMedium)
                    Text(
                        "Capture the moments that matter. Your private journal stays on this device.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                    Button(onClick = onCreate, modifier = Modifier.fillMaxWidth()) {
                        Text("＋  Write today's entry")
                    }
                    if (ocrAvailable) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
                        Text("CAPTURE FROM AN IMAGE", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                        OcrScriptSelector(ocrScript, onOcrScriptChange, urduOcrModelControlsEnabled)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            OutlinedButton(onClick = { onStartOcr(ocrScript) }, enabled = !ocrBusy, modifier = Modifier.weight(1f)) {
                                Text(if (ocrBusy) "Reading…" else "Choose image")
                            }
                            OutlinedButton(onClick = { onStartOcrCamera(ocrScript) }, enabled = !ocrBusy, modifier = Modifier.weight(1f)) {
                                Text("Take photo")
                            }
                        }
                        Text(
                            "On-device OCR · review before saving. Urdu needs the optional model from Settings; handwriting accuracy is not guaranteed.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
        item {
            val journalStats = listOf(
                Triple("Entries", entries.size.toString(), "Your journal"),
                Triple("Saved", savedCount.toString(), "Favorite moments"),
                Triple("This week", recentCount.toString(), "Last 7 days")
            )
            journalStats.chunked(if (wide) 3 else 2).forEach { statRow ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    statRow.forEach { (title, value, detail) ->
                        InsightStatCard(title, value, detail, Modifier.weight(1f))
                    }
                    if (statRow.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
        item {
            OutlinedTextField(
                value = search,
                onValueChange = onSearch,
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Search memories and tags") },
                leadingIcon = { Text("⌕", style = MaterialTheme.typography.headlineSmall) },
                trailingIcon = {
                    if (search.isNotEmpty()) TextButton(onClick = { onSearch("") }) { Text("Clear") }
                },
                singleLine = true,
                shape = RoundedCornerShape(18.dp)
            )
        }
        item {
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilterChip(selected = moodFilter == "ALL", onClick = { onMoodFilterChange("ALL") }, label = { Text("Any mood") })
                Mood.entries.forEach { mood ->
                    FilterChip(
                        selected = moodFilter == mood.name,
                        onClick = { onMoodFilterChange(if (moodFilter == mood.name) "ALL" else mood.name) },
                        label = { Text(mood.name.lowercase().replaceFirstChar { it.uppercase() }) }
                    )
                }
            }
        }
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilterChip(
                    selected = !showSavedOnly,
                    onClick = { onSavedOnlyChange(false) },
                    label = { Text("All memories · ${entries.size}") }
                )
                FilterChip(
                    selected = showSavedOnly,
                    onClick = { onSavedOnlyChange(true) },
                    label = { Text("★ Saved · ${entries.count { it.isFavorite }}") }
                )
            }
        }
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilterChip(selected = sortOrder == "newest", onClick = { onSortOrderChange("newest") }, label = { Text("Newest") })
                FilterChip(selected = sortOrder == "oldest", onClick = { onSortOrderChange("oldest") }, label = { Text("Oldest") })
                FilterChip(selected = sortOrder == "saved", onClick = { onSortOrderChange("saved") }, label = { Text("Saved first") })
            }
        }
        item {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("YOUR ENTRIES", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.weight(1f))
                Text("${filtered.size} of ${entries.size} memories", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        storageMessage?.let { message -> item { Text(message, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) } }
        if (filtered.isEmpty()) item {
            Card(shape = RoundedCornerShape(20.dp), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(20.dp)) {
                    Text(
                        when {
                            showSavedOnly && search.isBlank() -> "No saved memories yet"
                            search.isBlank() && entries.isEmpty() -> "Your story starts here"
                            else -> "No matching entries"
                        },
                        style = MaterialTheme.typography.titleLarge
                    )
                    Text(
                        when {
                            showSavedOnly && search.isBlank() -> "Save a memory with the star button and it will appear in this collection."
                            search.isBlank() && entries.isEmpty() -> "Create your first entry and capture a small moment."
                            else -> "Try another word, tag or collection filter."
                        }
                    )
                    if (search.isBlank() && !showSavedOnly) OutlinedButton(onClick = onCreate) { Text("Write today's entry") }
                }
            }
        }
        items(filtered, key = { it.id }) { entry ->
            Card(
                shape = RoundedCornerShape(24.dp),
                border = androidx.compose.foundation.BorderStroke(
                    1.dp,
                    MaterialTheme.colorScheme.outline.copy(alpha = 0.16f)
                ),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(Modifier.padding(if (compact) 15.dp else 20.dp), verticalArrangement = Arrangement.spacedBy(11.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(entry.title, style = MaterialTheme.typography.titleLarge)
                            Text(
                                entry.createdAt.toString().replace("T", " · ").substringBefore('.'),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.secondary
                            )
                        }
                        TextButton(onClick = { onFavorite(entry.id) }) {
                            Text(if (entry.isFavorite) "★ Saved" else "☆ Save")
                        }
                    }
                    if (entry.body.isNotBlank()) {
                        Text(entry.body, maxLines = 8, style = MaterialTheme.typography.bodyLarge)
                    }
                    entry.mood?.let {
                        Surface(shape = RoundedCornerShape(50), color = MaterialTheme.colorScheme.secondaryContainer) {
                            Text(
                                "Mood · ${it.name.lowercase().replace('_', ' ')}",
                                modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                        }
                    }
                    if (entry.tags.isNotEmpty()) {
                        Text(entry.tags.joinToString("   ") { "#$it" }, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary)
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        TextButton(onClick = { onEdit(entry) }, modifier = Modifier.weight(1f)) { Text("Edit") }
                        TextButton(onClick = { onDelete(entry.id) }, modifier = Modifier.weight(1f)) { Text("Delete") }
                    }
                    Row(
                        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedButton(onClick = { onAddAttachment(entry.id, "*/*") }) { Text("Attach file") }
                        OutlinedButton(onClick = { onRecordVoice(entry.id) }) { Text("Voice note") }
                        OutlinedButton(onClick = { onCaptureVideo(entry.id) }) { Text("Record video") }
                        OutlinedButton(onClick = { onAddAttachment(entry.id, "audio/*") }) { Text("Audio file") }
                        OutlinedButton(onClick = { onAddAttachment(entry.id, "video/*") }) { Text("Video file") }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        TextButton(onClick = { onToggleAttachments(entry.id) }) { Text("Attachments (${attachments[entry.id]?.size ?: 0})") }
                    }
                    if (attachmentExpanded[entry.id] == true && attachments.containsKey(entry.id)) {
                        attachments[entry.id].orEmpty().forEach { attachment ->
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(attachment.displayName, style = MaterialTheme.typography.bodyMedium, maxLines = 1)
                                    Text("${attachment.mimeType} · ${(attachment.sizeBytes / 1024).coerceAtLeast(1)} KB", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                TextButton(onClick = { onPreviewAttachment(entry.id, attachment.id) }) {
                                    Text(if (attachment.mimeType.startsWith("image/")) "Preview" else "Open / share")
                                }
                                TextButton(onClick = { onDeleteAttachment(entry.id, attachment.id) }) { Text("Remove") }
                            }
                        }
                        if (attachments[entry.id].isNullOrEmpty()) Text("No attachments yet.", style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }
        item { Text("VAULT STORAGE · Diary entries and attachments are encrypted locally; some app settings and database indexes may remain unencrypted.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}

@Composable
private fun EntryEditorDialog(initial: DiaryEntry?, initialBody: String = "", onDismiss: () -> Unit, onSave: (EntryDraft) -> Unit) {
    var title by remember(initial?.id) { mutableStateOf(initial?.title.orEmpty()) }
    var body by remember(initial?.id, initialBody) { mutableStateOf(initial?.body ?: initialBody) }
    var tags by remember(initial?.id) { mutableStateOf(initial?.tags?.joinToString(", ").orEmpty()) }
    var mood by remember(initial?.id) { mutableStateOf(initial?.mood) }
    var error by remember { mutableStateOf<String?>(null) }
    val wordCount = body.trim().split(Regex("\\s+")).count { it.isNotBlank() }
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(30.dp), color = MaterialTheme.colorScheme.surface,
            tonalElevation = 8.dp,
            border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.22f)),
            modifier = Modifier.fillMaxWidth().widthIn(max = 640.dp)
        ) {
            Column(
                Modifier.fillMaxWidth().heightIn(max = 760.dp).imePadding().verticalScroll(rememberScrollState()).padding(22.dp),
                verticalArrangement = Arrangement.spacedBy(15.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.primaryContainer) {
                        Text("✦", modifier = Modifier.padding(horizontal = 15.dp, vertical = 12.dp), color = MaterialTheme.colorScheme.onPrimaryContainer, style = MaterialTheme.typography.headlineSmall)
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(if (initial == null) "Capture a moment" else "Refine this memory", style = MaterialTheme.typography.headlineSmall)
                        Text("A private note, saved on this device", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text("LOCAL", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                }
                OutlinedTextField(
                    value = title, onValueChange = { title = it; error = null },
                    label = { Text("Give this moment a title") },
                    placeholder = { Text("A day worth remembering…") },
                    modifier = Modifier.fillMaxWidth(), singleLine = true, shape = RoundedCornerShape(18.dp)
                )
                Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    Text("YOUR STORY", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                    OutlinedTextField(
                        value = body, onValueChange = { body = it; error = null },
                        placeholder = { Text("Start writing. The little details matter…") },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 190.dp),
                        minLines = 6, shape = RoundedCornerShape(20.dp)
                    )
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("$wordCount words", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("${body.length} characters", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                OutlinedTextField(
                    value = tags, onValueChange = { tags = it }, label = { Text("Tags") },
                    placeholder = { Text("work, family, ideas") },
                    modifier = Modifier.fillMaxWidth(), singleLine = true, shape = RoundedCornerShape(18.dp)
                )
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("HOW DID IT FEEL?", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                        Mood.entries.forEach { item ->
                            FilterChip(
                                selected = mood == item,
                                onClick = { mood = if (mood == item) null else item },
                                label = { Text(item.name.lowercase().replaceFirstChar { it.uppercase() }) }
                            )
                        }
                    }
                }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(onClick = onDismiss, modifier = Modifier.weight(1f), shape = RoundedCornerShape(16.dp)) { Text("Cancel") }
                    Button(
                        onClick = {
                            val draft = EntryDraft(title, body, mood, tags)
                            when (val result = draft.validate()) {
                                DraftValidation.Valid -> onSave(draft)
                                is DraftValidation.Invalid -> error = result.message
                            }
                        },
                        modifier = Modifier.weight(1f), shape = RoundedCornerShape(16.dp)
                    ) { Text("Save memory  →") }
                }
            }
        }
    }
}
@Composable
private fun InsightsScreen(entries: List<DiaryEntry>, records: List<FeatureRecord>) {
    val stats = remember(entries) { LifeInsightsCalculator.calculate(entries) }
    val today = Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault()).date
    val taskSummary = remember(records, today) { taskProgressSummary(records, today.toString()) }
    val goalSummary = remember(records, today) { FeatureWorkspaceAnalytics.goalSummary(records, today.toString()) }
    val capsuleSummary = remember(records, today) { FeatureWorkspaceAnalytics.capsules(records, today.toString()) }
    val financeSummary = remember(records, today) { summarizeMoney(records, "PKR", today.toString().take(7)) }
    val workspaceCounts = remember(records) { records.groupingBy { it.feature }.eachCount() }
    val moodTrend = remember(entries, today) { MoodTrendCalculator.calculate(entries, today) }
    LazyColumn(contentPadding = PaddingValues(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { Text("Your life, in numbers", style = MaterialTheme.typography.headlineSmall) }
        item { Text("Calculated on this device. No AI, no account, no network.", style = MaterialTheme.typography.bodyMedium) }
        item { Text("Workspace overview", style = MaterialTheme.typography.titleLarge) }
        item {
            InsightStatCard(
                "Tasks",
                "${taskSummary.completed}/${taskSummary.total}",
                "${taskSummary.active} active · ${taskSummary.overdue} overdue"
            )
        }
        item {
            InsightStatCard(
                "Goals",
                "${goalSummary.completed}/${goalSummary.total}",
                "${goalSummary.active} active · ${goalSummary.overdue} overdue"
            )
        }
        item {
            InsightStatCard(
                "Time capsules",
                capsuleSummary.sealed.size.toString(),
                "${capsuleSummary.available.size} available · future-dated capsules stay hidden"
            )
        }
        item {
            InsightStatCard(
                "This month · PKR",
                formatMoneyMinorUnits(financeSummary.monthExpensesMinor),
                if (financeSummary.monthlyBudgetMinor > 0L)
                    "Spent · ${formatMoneyMinorUnits(financeSummary.budgetRemainingMinor)} budget remaining"
                else "Expenses recorded this month · no monthly budget set"
            )
        }
        item {
            InsightStatCard(
                "Private notes",
                (workspaceCounts[LifelogFeature.NOTES] ?: 0).toString(),
                "Quick notes stored in the local vault"
            )
        }
        item {
            InsightStatCard(
                "Memories",
                (workspaceCounts[LifelogFeature.MEMORIES] ?: 0).toString(),
                "Structured memory records"
            )
        }
        item { Text("Recent mood activity", style = MaterialTheme.typography.titleLarge) }
        item { InsightStatCard("Last 7 days", moodTrend.entriesLastSevenDays.toString(), "Mood entries · previous week: ${moodTrend.entriesPreviousSevenDays}") }
        item { InsightStatCard("Week-over-week", (if (moodTrend.weeklyChange > 0) "+" else "") + moodTrend.weeklyChange, "Change in mood-entry count, not mood quality") }
        item { InsightStatCard("Last 30 days", moodTrend.entriesLastThirtyDays.toString(), "Mood entries in the rolling 30-day window") }
        item {
            Text("Mood mix · last 7 days", style = MaterialTheme.typography.titleMedium)
            Mood.entries.forEach { mood ->
                Text("${mood.name.lowercase().replaceFirstChar { it.uppercase() }}: ${moodTrend.moodCountsLastSevenDays[mood] ?: 0}", style = MaterialTheme.typography.bodySmall)
            }
        }
        item { InsightStatCard("Entries", stats.totalEntries.toString(), "Memories written") }
        item { InsightStatCard("Favorites", stats.favoriteEntries.toString(), "Moments marked special") }
        item { InsightStatCard("Days journaled", stats.daysWithEntries.toString(), "Distinct dates with entries") }
        item { Text("Mood distribution", style = MaterialTheme.typography.titleLarge) }
        Mood.entries.forEach { mood -> item { InsightStatCard(mood.name.lowercase().replaceFirstChar { it.uppercase() }, (stats.moodCounts[mood] ?: 0).toString(), "Entries with this mood") } }
        item { Text("Common tags", style = MaterialTheme.typography.titleLarge) }
        if (stats.topTags.isEmpty()) item { Text("Tags will appear here after you add them to entries.") }
        stats.topTags.forEach { (tag, count) -> item { InsightStatCard("#$tag", count.toString(), "Tagged entries") } }
    }
}

@Composable
private fun FeatureScreen(
    feature: LifelogFeature,
    entries: List<DiaryEntry>,
    records: List<FeatureRecord>,
    sortOrder: String,
    onSortOrderChange: (String) -> Unit,
    goalStatusFilter: String,
    onGoalStatusFilterChange: (String) -> Unit,
    onJournal: () -> Unit,
    onCreate: () -> Unit,
    onEdit: (FeatureRecord) -> Unit,
    onDelete: (String) -> Unit,
    onUpdate: (FeatureRecord) -> Unit,
    onCheckIn: (FeatureRecord) -> Unit,
    bookmarkAttachments: Map<String, List<DiaryAttachmentItem>> = emptyMap(),
    onAddBookmarkAttachment: (String, String) -> Unit = { _, _ -> },
    onRefreshBookmarkAttachments: (String) -> Unit = {},
    onDeleteBookmarkAttachment: (String, String) -> Unit = { _, _ -> },
    onPreviewBookmarkAttachment: (String, String) -> Unit = { _, _ -> }
) {
    val uriHandler = LocalUriHandler.current
    var offlineReaderRecord by remember(feature) { mutableStateOf<FeatureRecord?>(null) }
    val currentRecords = records.filter { it.feature == feature && it.tags.none { tag -> tag.startsWith("habit-checkin:") } }
    var workspaceSearch by remember(feature) { mutableStateOf("") }
    var selectedWorkspaceTag by remember(feature) { mutableStateOf("ALL") }
    var selectedBookmarkFolder by remember(feature) { mutableStateOf("ALL") }
    var selectedMemoryCollection by remember(feature) { mutableStateOf("ALL") }
    var bookmarkFavoritesOnly by remember(feature) { mutableStateOf(false) }
    var timelineSourceFilter by remember(feature) { mutableStateOf("ALL") }
    var financeCurrency by remember(feature) { mutableStateOf("PKR") }
    val availableWorkspaceTags = WorkspaceTagFilter.availableTags(currentRecords)
    val availableBookmarkFolders = currentRecords.mapNotNull { BookmarkCodec.read(it)?.folder?.takeIf(String::isNotBlank) }.distinct().sorted()
    val availableMemoryCollections = MemoryMetadataCodec.collectionNames(currentRecords)
    val activeMemoryCollection = selectedMemoryCollection.takeIf { it == "ALL" || it == "UNFILED" || availableMemoryCollections.any { name -> name.equals(it, true) } } ?: "ALL"
    val activeBookmarkFolder = selectedBookmarkFolder.takeIf { it == "ALL" || it in availableBookmarkFolders } ?: "ALL"
    val activeWorkspaceTag = selectedWorkspaceTag.takeIf { selected ->
        selected == "ALL" || availableWorkspaceTags.any { it.equals(selected, ignoreCase = true) }
    } ?: "ALL"
    val workspaceSort = sortOrder
    val moodToday = Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault()).date
    val todayText = moodToday.toString()
    fun isGoalComplete(record: FeatureRecord): Boolean =
        record.status.trim().uppercase() in setOf("DONE", "COMPLETED", "COMPLETE", "ACHIEVED")
    fun isGoalOverdue(record: FeatureRecord): Boolean =
        !isGoalComplete(record) && record.targetDate?.let { it < todayText } == true
    val matchingRecords = currentRecords.filter { record ->
        val bookmarkFolder = if (feature == LifelogFeature.BOOKMARKS) BookmarkCodec.read(record)?.folder.orEmpty() else ""
        val bookmarkFavorite = feature == LifelogFeature.BOOKMARKS && BookmarkCodec.read(record)?.favorite == true
        val matchesSearch = workspaceSearch.isBlank() ||
            record.title.contains(workspaceSearch, true) ||
            record.body.contains(workspaceSearch, true) ||
            record.tags.any { it.contains(workspaceSearch, true) } ||
            bookmarkFolder.contains(workspaceSearch, true) ||
            (feature == LifelogFeature.MEMORIES && MemoryMetadataCodec.read(record)?.let { metadata ->
                listOfNotNull(metadata.person, metadata.place, metadata.rememberedOn, metadata.collection).any { it.contains(workspaceSearch, true) }
            } == true)
        val matchesGoalStatus = feature != LifelogFeature.GOALS || when (goalStatusFilter) {
            "active" -> !isGoalComplete(record) && !isGoalOverdue(record)
            "completed" -> isGoalComplete(record)
            "overdue" -> isGoalOverdue(record)
            else -> true
        }
        val matchesFolder = feature != LifelogFeature.BOOKMARKS || activeBookmarkFolder == "ALL" || bookmarkFolder == activeBookmarkFolder
        val matchesFavorites = feature != LifelogFeature.BOOKMARKS || !bookmarkFavoritesOnly || bookmarkFavorite
        val matchesMemoryCollection = feature != LifelogFeature.MEMORIES || MemoryMetadataCodec.belongsToCollection(record, activeMemoryCollection)
        matchesSearch && matchesGoalStatus && matchesFolder && matchesFavorites && matchesMemoryCollection && WorkspaceTagFilter.matches(record, activeWorkspaceTag)
    }
    val visibleRecords = when (workspaceSort) {
        "oldest" -> matchingRecords.sortedBy { it.createdAt }
        "due" -> matchingRecords.sortedWith(
            compareBy<FeatureRecord> { it.targetDate ?: "9999-12-31" }
                .thenByDescending { it.createdAt }
        )
        else -> matchingRecords.sortedByDescending { it.createdAt }
    }
    LaunchedEffect(feature, visibleRecords.map { it.id }) {
        if (feature == LifelogFeature.BOOKMARKS) visibleRecords.forEach(onRefreshBookmarkAttachments)
    }
    var calendarYear by remember { mutableIntStateOf(moodToday.year) }
    var calendarMonth by remember { mutableStateOf(moodToday.month) }
    var selectedMoodDate by remember { mutableStateOf(moodToday.toString()) }
    val calendar = remember(entries, calendarYear, calendarMonth) {
        MoodCalendarModel.build(entries, calendarYear, calendarMonth)
    }
    LazyColumn(contentPadding = PaddingValues(24.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item {
            WorkspaceHero(
                title = feature.label,
                subtitle = feature.subtitle,
                itemCount = currentRecords.size,
                primaryActionLabel = "＋ Add item",
                onPrimaryAction = onCreate,
                secondaryActionLabel = "Open journal",
                onSecondaryAction = onJournal
            )
        }
        if (feature == LifelogFeature.TASKS) {
            val progress = taskProgressSummary(currentRecords, todayText)
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        InsightStatCard("Completed", "${progress.completed}", "of ${progress.total} tasks", Modifier.weight(1f))
                        InsightStatCard("Active", "${progress.active}", "Still in progress", Modifier.weight(1f))
                        InsightStatCard("Overdue", "${progress.overdue}", "Past their due date", Modifier.weight(1f))
                    }
                    Text("Overall progress · ${progress.completionPercent}%", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                    LinearProgressIndicator(progress = { progress.completionPercent / 100f }, modifier = Modifier.fillMaxWidth())
                }
            }
        }
        if (feature == LifelogFeature.FINANCES) {
            val availableCurrencies = (listOf("PKR") + currentRecords.mapNotNull(::decodeMoneyTransaction).map { it.currency }).distinct().sorted()
            val selectedFinanceCurrency = financeCurrency.takeIf { it in availableCurrencies } ?: availableCurrencies.firstOrNull() ?: "PKR"
            val financeSummary = summarizeMoney(currentRecords, selectedFinanceCurrency, todayText.take(7))
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("RECORDED MONEY TOTALS · $selectedFinanceCurrency", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                        availableCurrencies.forEach { currency ->
                            FilterChip(selected = selectedFinanceCurrency == currency, onClick = { financeCurrency = currency }, label = { Text(currency) })
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        InsightStatCard("Income", "$selectedFinanceCurrency ${formatMoneyMinorUnits(financeSummary.incomeMinor)}", "Recorded inflow", Modifier.weight(1f))
                        InsightStatCard("Expenses", "$selectedFinanceCurrency ${formatMoneyMinorUnits(financeSummary.expenseMinor)}", "Recorded outflow", Modifier.weight(1f))
                    }
                    InsightStatCard("Net balance", "$selectedFinanceCurrency ${formatMoneyMinorUnits(financeSummary.balanceMinor)}", "${financeSummary.transactionCount} transactions · all recorded dates", Modifier.fillMaxWidth())
                    InsightStatCard("Budget · ${financeSummary.month ?: todayText.take(7)}", "$selectedFinanceCurrency ${formatMoneyMinorUnits(financeSummary.monthlyBudgetMinor)}", "Spent: $selectedFinanceCurrency ${formatMoneyMinorUnits(financeSummary.monthExpensesMinor)} · Remaining: $selectedFinanceCurrency ${formatMoneyMinorUnits(financeSummary.budgetRemainingMinor)}", Modifier.fillMaxWidth())
                    if (financeSummary.monthlyBudgetMinor > 0L) {
                        val budgetUsage = (financeSummary.monthExpensesMinor.toDouble() / financeSummary.monthlyBudgetMinor.toDouble()).coerceAtLeast(0.0)
                        Text("Budget used · ${(budgetUsage * 100).toInt()}%", style = MaterialTheme.typography.labelMedium, color = if (budgetUsage > 1.0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
                        LinearProgressIndicator(progress = { budgetUsage.coerceIn(0.0, 1.0).toFloat() }, modifier = Modifier.fillMaxWidth(), color = if (budgetUsage > 1.0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
                    }
                    Text("Totals are lifetime totals for $selectedFinanceCurrency entries; other currencies are kept separate.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        if (feature == LifelogFeature.NOTES) {
            item { InsightStatCard("Saved notes", currentRecords.size.toString(), "Private notes stored in your LIFELOG workspace") }
        }
        if (feature == LifelogFeature.BOOKMARKS) {
            item { InsightStatCard("Saved links", currentRecords.size.toString(), "URLs, reading notes and folders in your private library") }
        }
        if (feature == LifelogFeature.MEMORIES) {
            val unfiledCount = currentRecords.count { MemoryMetadataCodec.belongsToCollection(it, "UNFILED") }
            item {
                InsightStatCard("Memory collections", availableMemoryCollections.size.toString(), "${unfiledCount} unfiled memories · ${currentRecords.size} total records")
            }
        }
        item {
            OutlinedTextField(
                value = workspaceSearch,
                onValueChange = { workspaceSearch = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Search ${feature.label.lowercase()}") },
                leadingIcon = { Text("⌕", style = MaterialTheme.typography.headlineSmall) },
                trailingIcon = {
                    if (workspaceSearch.isNotEmpty()) {
                        TextButton(onClick = { workspaceSearch = "" }) { Text("Clear") }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(18.dp)
            )
        }
        if (feature == LifelogFeature.MEMORIES) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("MEMORY COLLECTIONS", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        FilterChip(selected = activeMemoryCollection == "ALL", onClick = { selectedMemoryCollection = "ALL" }, label = { Text("All memories") })
                        FilterChip(selected = activeMemoryCollection == "UNFILED", onClick = { selectedMemoryCollection = "UNFILED" }, label = { Text("Unfiled") })
                        availableMemoryCollections.forEach { collection ->
                            FilterChip(
                                selected = activeMemoryCollection.equals(collection, true),
                                onClick = { selectedMemoryCollection = if (activeMemoryCollection.equals(collection, true)) "ALL" else collection },
                                label = { Text(collection) }
                            )
                        }
                    }
                    Text("Search also checks people, places, remembered dates and collection names.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        if (feature == LifelogFeature.BOOKMARKS) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("BOOKMARK COLLECTIONS", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        FilterChip(
                            selected = activeBookmarkFolder == "ALL",
                            onClick = { selectedBookmarkFolder = "ALL" },
                            label = { Text("All folders") }
                        )
                        availableBookmarkFolders.forEach { folder ->
                            FilterChip(
                                selected = activeBookmarkFolder == folder,
                                onClick = { selectedBookmarkFolder = if (selectedBookmarkFolder == folder) "ALL" else folder },
                                label = { Text(folder) }
                            )
                        }
                        FilterChip(
                            selected = bookmarkFavoritesOnly,
                            onClick = { bookmarkFavoritesOnly = !bookmarkFavoritesOnly },
                            label = { Text("★ Favorites") }
                        )
                    }
                }
            }
        }
        if (availableWorkspaceTags.isNotEmpty()) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("FILTER BY TAG", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChip(
                            selected = activeWorkspaceTag == "ALL",
                            onClick = { selectedWorkspaceTag = "ALL" },
                            label = { Text("All tags") }
                        )
                        availableWorkspaceTags.forEach { tag ->
                            FilterChip(
                                selected = activeWorkspaceTag.equals(tag, ignoreCase = true),
                                onClick = { selectedWorkspaceTag = if (selectedWorkspaceTag.equals(tag, true)) "ALL" else tag },
                                label = { Text(tag) }
                            )
                        }
                    }
                }
            }
        }
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilterChip(selected = workspaceSort == "newest", onClick = { onSortOrderChange("newest") }, label = { Text("Newest") })
                FilterChip(selected = workspaceSort == "oldest", onClick = { onSortOrderChange("oldest") }, label = { Text("Oldest") })
                FilterChip(selected = workspaceSort == "due", onClick = { onSortOrderChange("due") }, label = { Text("Due date") })
            }
            Text(
                "Showing ${visibleRecords.size} of ${currentRecords.size} items",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (feature == LifelogFeature.GOALS) {
            item {
                Text("GOAL STATUS", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FilterChip(selected = goalStatusFilter == "all", onClick = { onGoalStatusFilterChange("all") }, label = { Text("All · ${currentRecords.size}") })
                    FilterChip(selected = goalStatusFilter == "active", onClick = { onGoalStatusFilterChange("active") }, label = { Text("Active · ${currentRecords.count { !isGoalComplete(it) && !isGoalOverdue(it) }}") })
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                    FilterChip(selected = goalStatusFilter == "completed", onClick = { onGoalStatusFilterChange("completed") }, label = { Text("Completed · ${currentRecords.count { isGoalComplete(it) }}") })
                    FilterChip(selected = goalStatusFilter == "overdue", onClick = { onGoalStatusFilterChange("overdue") }, label = { Text("Overdue · ${currentRecords.count { isGoalOverdue(it) }}") })
                }
            }
        }
        when (feature) {
            LifelogFeature.MOOD -> {
                val selectedDay = calendar.cells.firstOrNull { it.date?.toString() == selectedMoodDate }
                val selectedDateEntries = entries.filter {
                    it.createdAt.toLocalDateTime(TimeZone.currentSystemDefault()).date.toString() == selectedMoodDate
                }.sortedByDescending { it.createdAt }
                item {
                    Card(shape = RoundedCornerShape(20.dp), modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(onClick = {
                                    val shifted = MoodCalendarModel.shift(calendarYear, calendarMonth, -1)
                                    calendarYear = shifted.first; calendarMonth = shifted.second
                                }) { Text("‹", style = MaterialTheme.typography.headlineMedium) }
                                Text("${calendarMonth.name.lowercase().replaceFirstChar { it.uppercase() }} ${calendarYear}", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                                TextButton(onClick = {
                                    calendarYear = moodToday.year
                                    calendarMonth = moodToday.month
                                    selectedMoodDate = moodToday.toString()
                                }) { Text("Today") }
                                IconButton(onClick = {
                                    val shifted = MoodCalendarModel.shift(calendarYear, calendarMonth, 1)
                                    calendarYear = shifted.first; calendarMonth = shifted.second
                                }) { Text("›", style = MaterialTheme.typography.headlineMedium) }
                            }
                            Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                                listOf("M", "T", "W", "T", "F", "S", "S").forEach { label ->
                                    Text(label, modifier = Modifier.weight(1f), textAlign = androidx.compose.ui.text.style.TextAlign.Center, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                            calendar.cells.chunked(7).forEach { week ->
                                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxWidth()) {
                                    week.forEach { cell ->
                                        val dateText = cell.date?.toString()
                                        val isSelected = dateText != null && dateText == selectedMoodDate
                                        val mood = cell.primaryMood
                                        Surface(
                                            modifier = Modifier.weight(1f).aspectRatio(1f).then(if (dateText != null) Modifier.clickable { selectedMoodDate = dateText } else Modifier),
                                            shape = RoundedCornerShape(10.dp),
                                            color = when {
                                                isSelected -> MaterialTheme.colorScheme.primaryContainer
                                                mood != null -> moodCalendarHeatColor(mood, cell.entryCount)
                                                else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
                                            }
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                if (cell.date != null) {
                                                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                                                        Text(cell.date.dayOfMonth.toString(), style = MaterialTheme.typography.bodyMedium, color = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface)
                                                        if (cell.entryCount > 0) Text("•", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                            Text("${calendar.moodDays} mood days · ${calendar.entriesWithMood} entries this month", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text("Heat tint reflects daily mood-entry intensity: 1 · 2 · 3+", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            selectedDay?.let { day ->
                                Text(selectedMoodDate, style = MaterialTheme.typography.titleMedium)
                                if (day.entryCount == 0) Text("No mood recorded for this day.")
                                else Text(day.moodCounts.filterValues { it > 0 }.entries.joinToString(" · ") { it.key.name.lowercase().replaceFirstChar { ch -> ch.uppercase() } + ": " + it.value })
                                if (selectedDateEntries.isEmpty()) {
                                    Text("No journal entries on this date.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                } else {
                                    Text("JOURNAL ENTRIES · ${selectedDateEntries.size}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                                    selectedDateEntries.forEach { entry ->
                                        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                            Text(entry.title.ifBlank { "Untitled entry" }, style = MaterialTheme.typography.titleSmall)
                                            if (entry.body.isNotBlank()) {
                                                Text(entry.body, maxLines = 2, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            }
                                            entry.mood?.let { mood ->
                                                Text(mood.name.lowercase().replaceFirstChar { ch -> ch.uppercase() }, style = MaterialTheme.typography.labelSmall, color = moodCalendarColor(mood))
                                            }
                                        }
                                        if (entry != selectedDateEntries.last()) Divider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                                    }
                                }
                            }
                        }
                    }
                }
                val days = FeatureWorkspaceAnalytics.moodCalendar(entries)
                item { InsightStatCard("Mood days", days.size.toString(), "Days with recorded journal moods") }
                item { InsightStatCard("Mood entries", days.sumOf { it.entryCount }.toString(), "Total mood-tagged entries") }
            }
            LifelogFeature.TIMELINE -> {
                val today = Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault()).date.toString()
                val timeline = TimelineFilter.apply(
                    FeatureWorkspaceAnalytics.timeline(entries, records, today),
                    query = workspaceSearch,
                    source = timelineSourceFilter
                )
                item {
                    Text("TIMELINE SOURCE", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf("ALL" to "All", "Journal" to "Journal", "Workspace" to "Workspace").forEach { (source, label) ->
                            FilterChip(
                                selected = timelineSourceFilter == source,
                                onClick = { timelineSourceFilter = source },
                                label = { Text(label) }
                            )
                        }
                    }
                    Text(
                        "${timeline.size} matching events",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (timeline.isEmpty()) {
                    item { WorkspaceEmptyState("No timeline events", "Try a different search or source filter.") }
                }
                timeline.forEach { event ->
                    item {
                        Card(shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(event.title, style = MaterialTheme.typography.titleMedium)
                                Text(event.source + " · " + event.date.substringBefore('T'), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                if (event.body.isNotBlank()) Text(event.body, maxLines = 3)
                            }
                        }
                    }
                }
            }
            LifelogFeature.GOALS -> {
                val today = Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault()).date.toString()
                val summary = FeatureWorkspaceAnalytics.goalSummary(records, today)
                item { InsightStatCard("Completion", summary.completionPercent.toString() + "%", summary.completed.toString() + " of " + summary.total + " goals completed") }
                item { InsightStatCard("Active", summary.active.toString(), "Goals not marked complete") }
                item { InsightStatCard("Overdue", summary.overdue.toString(), "Past target date and not completed") }
                currentRecords.forEach { habit ->
                    val progress = FeatureWorkspaceAnalytics.habitProgress(records, habit.id, today)
                    item {
                        Card(shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(habit.title, style = MaterialTheme.typography.titleMedium)
                                Text("Schedule: ${FeatureWorkspaceAnalytics.habitScheduleLabel(habit)}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.secondary)
                                Text("${progress.currentStreak} day streak · best ${progress.longestStreak} · ${progress.totalCheckIns} total check-ins", style = MaterialTheme.typography.bodyMedium)
                                Text("Last 7 days: ${progress.checkInsLastSevenDays}/${progress.scheduledDaysLastSevenDays} scheduled days completed", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary)
                                val habitWeek = FeatureWorkspaceAnalytics.habitWeek(records, habit.id, today)
                                Text("WEEKLY TRACKER", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    habitWeek.forEach { day ->
                                        val dayColor = when {
                                            day.completed -> MaterialTheme.colorScheme.primaryContainer
                                            day.isToday -> MaterialTheme.colorScheme.secondaryContainer
                                            day.scheduled && day.date < today -> MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.72f)
                                            day.scheduled -> MaterialTheme.colorScheme.surfaceVariant
                                            else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
                                        }
                                        Surface(
                                            modifier = Modifier.weight(1f),
                                            shape = RoundedCornerShape(10.dp),
                                            color = dayColor
                                        ) {
                                            Column(
                                                modifier = Modifier.padding(vertical = 7.dp),
                                                horizontalAlignment = Alignment.CenterHorizontally,
                                                verticalArrangement = Arrangement.spacedBy(2.dp)
                                            ) {
                                                Text(day.weekday, style = MaterialTheme.typography.labelSmall)
                                                Text(
                                                    when {
                                                        day.completed -> "✓"
                                                        !day.scheduled -> "–"
                                                        day.isToday -> "•"
                                                        else -> "○"
                                                    },
                                                    style = MaterialTheme.typography.titleMedium,
                                                    color = if (day.completed) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                                Text(day.date.takeLast(2), style = MaterialTheme.typography.labelSmall)
                                            }
                                        }
                                    }
                                }
                                val weeklyRate = if (progress.scheduledDaysLastSevenDays == 0) 0f
                                    else progress.checkInsLastSevenDays.toFloat() / progress.scheduledDaysLastSevenDays.toFloat()
                                LinearProgressIndicator(
                                    progress = { weeklyRate.coerceIn(0f, 1f) },
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Button(onClick = { onCheckIn(habit) }, enabled = !progress.completedToday) {
                                    Text(if (progress.completedToday) "Done today ✓" else "Mark today done")
                                }
                            }
                        }
                    }
                }
            }
            LifelogFeature.CAPSULES -> {
                val today = Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault()).date.toString()
                val availability = FeatureWorkspaceAnalytics.capsules(records, today)
                item { InsightStatCard("Available", availability.available.size.toString(), "Capsules whose unlock date has arrived") }
                item { InsightStatCard("Sealed", availability.sealed.size.toString(), "Future-dated capsules") }
            }
            else -> Unit
        }
        if (currentRecords.isEmpty() || visibleRecords.isEmpty()) item {
            WorkspaceEmptyState(
                title = if (currentRecords.isEmpty()) "Nothing here yet" else "No matching items",
                detail = if (currentRecords.isEmpty()) "Add your first item to start building this part of your life archive."
                    else "Try a different title, note or tag, or clear your search.",
                actionLabel = if (currentRecords.isEmpty()) "Add first item" else null,
                onAction = if (currentRecords.isEmpty()) onCreate else null
            )
        }
        items(visibleRecords, key = { it.id }) { record ->
            Card(shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(record.title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                        Text(record.status, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                    }
                    val today = Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault()).date.toString()
                    val capsuleSealed = FeatureWorkspaceAnalytics.isCapsuleSealed(record, today)
                    if (capsuleSealed) {
                        Text("Sealed until ${record.targetDate}. Content is hidden until the unlock date.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
                    } else if (record.body.isNotBlank()) {
                        val narrative = when (feature) {
                            LifelogFeature.TRAVEL -> FeatureWorkspaceAnalytics.travelNarrative(record)
                            LifelogFeature.LEGACY -> record.body.substringBefore("[[LIFELOG_LEGACY_PLAN_V1]]").trim()
                            LifelogFeature.BOOKMARKS -> BookmarkCodec.notes(record)
                            else -> record.body
                        }
                        if (narrative.isNotBlank()) Text(narrative, style = MaterialTheme.typography.bodyMedium)
                    }
                    if (feature == LifelogFeature.BOOKMARKS) {
                        BookmarkCodec.read(record)?.let { bookmark ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(bookmark.url, modifier = Modifier.weight(1f).clickable { runCatching { uriHandler.openUri(bookmark.url) } }, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
                                TextButton(onClick = { runCatching { uriHandler.openUri(bookmark.url) } }) { Text("Open ↗") }
                            }
                            if (bookmark.description.isNotBlank()) Text(bookmark.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(listOfNotNull(bookmark.siteName.takeIf { it.isNotBlank() }, bookmark.folder, if (bookmark.favorite) "★ Favorite" else null).joinToString(" · "), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.secondary)
                            if (bookmark.highlights.isNotBlank()) Text("HIGHLIGHT · ${bookmark.highlights}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary)
                            if (BookmarkCodec.archiveHtml(record).isNotBlank()) {
                                TextButton(onClick = { offlineReaderRecord = record }) { Text("Read offline · saved snapshot") }
                            }
                            val savedAttachments = bookmarkAttachments[record.id].orEmpty()
                            Text("FILES · ${savedAttachments.size}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.secondary)
                            savedAttachments.forEach { attachment ->
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text(attachment.displayName, style = MaterialTheme.typography.bodySmall, maxLines = 1)
                                        Text("${attachment.mimeType} · ${attachment.sizeBytes / 1024} KB", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    TextButton(onClick = { onPreviewBookmarkAttachment(record.id, attachment.id) }) { Text("Open") }
                                    TextButton(onClick = { onDeleteBookmarkAttachment(record.id, attachment.id) }) { Text("Remove") }
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                TextButton(onClick = { onAddBookmarkAttachment(record.id, "image/*") }) { Text("＋ Image") }
                                TextButton(onClick = { onAddBookmarkAttachment(record.id, "application/pdf") }) { Text("＋ PDF") }
                            }
                        }
                    }
                    if (feature == LifelogFeature.LEGACY) {
                        LegacyPlanCodec.read(record)?.let { plan ->
                            Text(if (plan.recipientName.isBlank()) "Recipient not assigned" else "Prepared for " + plan.recipientName + plan.relationship.takeIf { it.isNotBlank() }?.let { " · " + it }.orEmpty(), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.secondary)
                            Text(if (plan.recipientConsentRecorded) "Recipient discussion checklist marked" else "Recipient discussion not marked", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            if (plan.instructions.isNotBlank()) Text("Private instructions saved · " + plan.instructions.length + " characters", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    if (feature == LifelogFeature.MEMORIES) {
                        MemoryMetadataCodec.read(record)?.let { metadata ->
                            val details = listOfNotNull(
                                metadata.person?.let { "With $it" },
                                metadata.place,
                                metadata.rememberedOn,
                                metadata.collection?.let { "Collection · $it" }
                            )
                            if (details.isNotEmpty()) Text(details.joinToString("  ·  "), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.secondary)
                        }
                    }
                    if (feature == LifelogFeature.TRAVEL) {
                        val stops = FeatureWorkspaceAnalytics.travelItinerary(record)
                        if (stops.isNotEmpty()) {
                            Text("ITINERARY · ${stops.size} stops", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                            stops.take(3).forEach { stop ->
                                Text(
                                    listOfNotNull(stop.date, stop.time, stop.place).joinToString(" · ") +
                                        stop.note.takeIf { it.isNotBlank() }?.let { " — $it" }.orEmpty(),
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                            if (stops.size > 3) Text("+ ${stops.size - 3} more stops", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                    if (feature == LifelogFeature.TASKS) {
                        val percent = taskProgressPercent(record)
                        val priority = record.tags.firstOrNull { it.startsWith("task-priority:") }?.removePrefix("task-priority:")
                        val reminder = record.tags.firstOrNull { it.startsWith("task-reminder-time:") }?.removePrefix("task-reminder-time:")
                        Text("${priority?.let { "Priority · $it" } ?: "Priority · Normal"}${reminder?.let { "  ·  Reminder preference $it" }.orEmpty()}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.secondary)
                        Text("Progress · $percent%", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                        LinearProgressIndicator(progress = { percent / 100f }, modifier = Modifier.fillMaxWidth())
                    }
                    if (feature == LifelogFeature.FINANCES) {
                        decodeMoneyTransaction(record)?.let { transaction ->
                            val prefix = when (transaction.direction) { MoneyDirection.INCOME -> "+"; MoneyDirection.EXPENSE -> "−"; MoneyDirection.BUDGET -> "Budget" }
                            Text(
                                "$prefix ${transaction.currency} ${formatMoneyMinorUnits(transaction.amountMinor)} · ${transaction.category}",
                                style = MaterialTheme.typography.titleMedium,
                                color = when (transaction.direction) { MoneyDirection.INCOME -> MaterialTheme.colorScheme.primary; MoneyDirection.EXPENSE -> MaterialTheme.colorScheme.error; MoneyDirection.BUDGET -> MaterialTheme.colorScheme.tertiary }
                            )
                        }
                    }
                    if (feature == LifelogFeature.GOALS) {
                        FeatureWorkspaceAnalytics.goalProgressPercent(record)?.let { percent ->
                            Text("Progress · $percent%", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                            LinearProgressIndicator(progress = { percent / 100f }, modifier = Modifier.fillMaxWidth())
                        }
                        val milestones = FeatureWorkspaceAnalytics.goalMilestones(record)
                        if (milestones.isNotEmpty()) {
                            val completedMilestones = milestones.count { it.completed }
                            Text("Milestones · $completedMilestones/${milestones.size} complete", style = MaterialTheme.typography.labelMedium)
                            milestones.take(3).forEachIndexed { index, milestone ->
                                val timing = FeatureWorkspaceAnalytics.milestoneTiming(milestone, today)
                                val timingLabel = when (timing) {
                                    MilestoneTiming.COMPLETED -> "Done"
                                    MilestoneTiming.DUE_TODAY -> "Due today"
                                    MilestoneTiming.OVERDUE -> "Overdue"
                                    MilestoneTiming.UPCOMING -> "Upcoming"
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text(
                                            "${if (milestone.completed) "✓" else "○"} ${milestone.date} · ${milestone.title}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = if (milestone.completed) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Text(
                                            timingLabel,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (timing == MilestoneTiming.OVERDUE) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    TextButton(onClick = {
                                        onUpdate(FeatureWorkspaceAnalytics.updateGoalMilestone(record, index, !milestone.completed))
                                    }) {
                                        Text(if (milestone.completed) "Reopen" else "Done")
                                    }
                                }
                            }
                            if (milestones.size > 3) Text("+ ${milestones.size - 3} more milestones", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                    record.targetDate?.let { Text("Target date: $it", style = MaterialTheme.typography.labelMedium) }
                    val visibleTags = record.tags.filterNot {
                        it.startsWith("task-progress:") || it.startsWith("task-priority:") || it.startsWith("task-reminder-time:") ||
                            it.startsWith("money-amount-minor:") || it.startsWith("money-currency:") || it.startsWith("money-direction:") || it.startsWith("money-category:") ||
                            it.startsWith("task-progress:") || it.startsWith("task-priority:") || it.startsWith("task-reminder-time:") ||
            it.startsWith("money-amount-minor:") || it.startsWith("money-currency:") || it.startsWith("money-direction:") || it.startsWith("money-category:") ||
            it.startsWith("habit-days:") || it.startsWith("habit-reminder:") || it.startsWith("goal-progress:") || it.startsWith("goal-milestones:") || it.startsWith("dream-sleep-quality:") || it.startsWith("dream-lucidity:") || it.startsWith("bookmark-attachment-v1:") ||
            it.startsWith("memory-person:") || it.startsWith("memory-place:") || it.startsWith("memory-date:") || it.startsWith("memory-collection:") || it.startsWith("legacy-plan:") || it.startsWith("bookmark-attachment-v1:")
                    }
                    if (visibleTags.isNotEmpty()) Text(visibleTags.joinToString("  ") { "#$it" }, style = MaterialTheme.typography.bodySmall)
                    if (feature == LifelogFeature.DREAMS) {
                        val sleepRating = FeatureWorkspaceAnalytics.dreamSleepQuality(record)
                        val lucidityRating = FeatureWorkspaceAnalytics.dreamLucidity(record)
                        if (sleepRating != null || lucidityRating != null) {
                            Text(
                                listOfNotNull(sleepRating?.let { "Sleep $it/5" }, lucidityRating?.let { "Lucidity $it/5" }).joinToString(" · "),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.secondary
                            )
                        }
                    }
                    Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                        if (feature == LifelogFeature.GOALS && record.status.trim().uppercase() !in setOf("DONE", "COMPLETED", "COMPLETE", "ACHIEVED")) {
                            TextButton(onClick = { onUpdate(record.copy(status = "DONE")) }) { Text("Mark complete") }
                        }
                        if (feature == LifelogFeature.TASKS && record.status.trim().uppercase() !in setOf("DONE", "COMPLETED", "COMPLETE")) {
                            TextButton(onClick = { onUpdate(withTaskProgress(record, 100)) }) { Text("Complete task ✓") }
                        }
                        if (!capsuleSealed) TextButton(onClick = { onEdit(record) }) { Text("Edit") }
                        TextButton(onClick = { onDelete(record.id) }) { Text("Delete") }
                    }
                }
            }
        }
        item { Text("LOCAL VAULT · Journal and workspace records are encrypted at rest. Record IDs and timestamps remain visible.", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelSmall) }
    }
    offlineReaderRecord?.let { record -> BookmarkOfflineReaderDialog(record) { offlineReaderRecord = null } }
}

@Composable
private fun BookmarkOfflineReaderDialog(record: FeatureRecord, onDismiss: () -> Unit) {
    val text = remember(record.id, record.body) { BookmarkHtmlMetadataParser.readableText(BookmarkCodec.archiveHtml(record)) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(record.title) },
        text = {
            Column(Modifier.heightIn(max = 520.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("OFFLINE SNAPSHOT · PLAIN TEXT VIEW", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.secondary)
                Text(text.take(40_000), style = MaterialTheme.typography.bodyMedium)
                if (text.length > 40_000) Text("Preview limited to the first 40,000 characters. The complete HTML snapshot remains saved in the encrypted record.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } }
    )
}

@Composable
private fun FeatureRecordDialog(
    feature: LifelogFeature,
    initial: FeatureRecord?,
    onDismiss: () -> Unit,
    onSave: (title: String, body: String, targetDate: String, status: String, tags: String) -> Unit
) {
    var title by remember(initial?.id) { mutableStateOf(initial?.title.orEmpty()) }
    var body by remember(initial?.id) {
        mutableStateOf(initial?.let { when (feature) { LifelogFeature.TRAVEL -> FeatureWorkspaceAnalytics.travelNarrative(it); LifelogFeature.BOOKMARKS -> BookmarkCodec.notes(it); else -> it.body } }.orEmpty())
    }
    val existingBookmark = remember(initial?.id) { initial?.let(BookmarkCodec::read) ?: BookmarkMetadata("") }
    var bookmarkUrl by remember(initial?.id) { mutableStateOf(existingBookmark.url) }
    var bookmarkFolder by remember(initial?.id) { mutableStateOf(existingBookmark.folder) }
    var bookmarkFavorite by remember(initial?.id) { mutableStateOf(existingBookmark.favorite) }
    var bookmarkHighlights by remember(initial?.id) { mutableStateOf(existingBookmark.highlights) }
    var bookmarkPageMetadata by remember(initial?.id) {
        mutableStateOf(BookmarkPageMetadata(existingBookmark.pageTitle, existingBookmark.description, existingBookmark.imageUrl, existingBookmark.siteName, existingBookmark.archivedHtml))
    }
    var bookmarkFetchBusy by remember(initial?.id) { mutableStateOf(false) }
    var bookmarkFetchMessage by remember(initial?.id) { mutableStateOf("") }
    val bookmarkScope = rememberCoroutineScope()
    var travelItineraryText by remember(initial?.id) {
        mutableStateOf(initial?.let(FeatureWorkspaceAnalytics::travelItineraryEditorText).orEmpty())
    }
    var targetDate by remember(initial?.id) { mutableStateOf(initial?.targetDate ?: if (feature == LifelogFeature.FINANCES) Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault()).date.toString() else "") }
    var status by remember(initial?.id) { mutableStateOf(initial?.status ?: "OPEN") }
    var goalProgress by remember(initial?.id) {
        mutableStateOf(initial?.tags?.firstOrNull { it.startsWith("goal-progress:") }?.removePrefix("goal-progress:").orEmpty())
    }
    var taskProgress by remember(initial?.id) {
        mutableStateOf(initial?.let(::taskProgressPercent)?.toString() ?: "0")
    }
    var taskPriority by remember(initial?.id) {
        mutableStateOf(initial?.tags?.firstOrNull { it.startsWith("task-priority:") }?.removePrefix("task-priority:") ?: "Normal")
    }
    var taskReminderTime by remember(initial?.id) {
        mutableStateOf(initial?.tags?.firstOrNull { it.startsWith("task-reminder-time:") }?.removePrefix("task-reminder-time:").orEmpty())
    }
    var moneyAmount by remember(initial?.id) {
        mutableStateOf(initial?.let(::decodeMoneyTransaction)?.let { formatMoneyMinorUnits(it.amountMinor) }.orEmpty())
    }
    var moneyCurrency by remember(initial?.id) {
        mutableStateOf(initial?.let(::decodeMoneyTransaction)?.currency ?: "PKR")
    }
    var moneyDirection by remember(initial?.id) {
        mutableStateOf(initial?.let(::decodeMoneyTransaction)?.direction ?: MoneyDirection.EXPENSE)
    }
    var moneyCategory by remember(initial?.id) {
        mutableStateOf(initial?.let(::decodeMoneyTransaction)?.category ?: "Other")
    }
    var milestoneText by remember(initial?.id) {
        mutableStateOf(initial?.let(FeatureWorkspaceAnalytics::goalMilestoneEditorText).orEmpty())
    }
    var tags by remember(initial?.id) { mutableStateOf(initial?.tags?.filterNot {
        it.startsWith("habit-days:") || it.startsWith("habit-reminder:") || it.startsWith("goal-progress:") ||
            it.startsWith("goal-milestones:") || it.startsWith("dream-sleep-quality:") || it.startsWith("dream-lucidity:") ||
            it.startsWith("memory-person:") || it.startsWith("memory-place:") || it.startsWith("memory-date:") || it.startsWith("memory-collection:")
    }?.joinToString(", ").orEmpty()) }
    var habitDays by remember(initial?.id) {
        mutableStateOf(initial?.tags?.firstOrNull { it.startsWith("habit-days:") }?.removePrefix("habit-days:")?.split('+', ',')?.joinToString(", ").orEmpty())
    }
    var habitReminderTime by remember(initial?.id) {
        mutableStateOf(initial?.let(FeatureWorkspaceAnalytics::habitReminderTime).orEmpty())
    }
    var dreamSleepQuality by remember(initial?.id) {
        mutableStateOf(initial?.let(FeatureWorkspaceAnalytics::dreamSleepQuality)?.toString().orEmpty())
    }
    var dreamLucidity by remember(initial?.id) {
        mutableStateOf(initial?.let(FeatureWorkspaceAnalytics::dreamLucidity)?.toString().orEmpty())
    }
    val existingMemoryMetadata = remember(initial?.id) {
        initial?.let(MemoryMetadataCodec::read) ?: MemoryMetadata()
    }
    var memoryPerson by remember(initial?.id) { mutableStateOf(existingMemoryMetadata.person.orEmpty()) }
    var memoryPlace by remember(initial?.id) { mutableStateOf(existingMemoryMetadata.place.orEmpty()) }
    var memoryDate by remember(initial?.id) { mutableStateOf(existingMemoryMetadata.rememberedOn.orEmpty()) }
    var memoryCollection by remember(initial?.id) { mutableStateOf(existingMemoryMetadata.collection.orEmpty()) }
    val existingLegacyPlan = remember(initial?.id) { initial?.let(LegacyPlanCodec::read) ?: LegacyPlan() }
    var legacyRecipient by remember(initial?.id) { mutableStateOf(existingLegacyPlan.recipientName) }
    var legacyContact by remember(initial?.id) { mutableStateOf(existingLegacyPlan.recipientContact) }
    var legacyRelationship by remember(initial?.id) { mutableStateOf(existingLegacyPlan.relationship) }
    var legacyInstructions by remember(initial?.id) { mutableStateOf(existingLegacyPlan.instructions) }
    var legacyConsent by remember(initial?.id) { mutableStateOf(existingLegacyPlan.recipientConsentRecorded) }
    var error by remember { mutableStateOf<String?>(null) }
    val captureTemplate = when (feature) {
        LifelogFeature.DREAMS -> "Dream narrative:\n\nEmotions:\n\nPeople and places:\n\nMemorable details:\n"
        LifelogFeature.TRAVEL -> "Trip overview:\n\nPlaces visited / planned:\n\nItinerary and dates:\n\nHighlights:\n\nNotes:"
        LifelogFeature.MEMORIES -> "Memory context:\n\nPeople / place:\n\nWhat happened:\n\nWhy this matters:"
        LifelogFeature.CAPSULES -> "Message to my future self:\n\nWhat is happening in my life now:\n\nWhat I hope to remember:\n\nA note for the unlock date:"
        LifelogFeature.LEGACY -> "Personal instructions:\n\nImportant contacts (store only what is necessary):\n\nWhere to find important documents:\n\nRecovery and access notes:\n\nLast reviewed:"
        else -> null
    }
    Dialog(onDismissRequest = onDismiss) {
        BoxWithConstraints {
            val dialogMaxHeight = maxHeight * 0.9f
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier.fillMaxWidth().heightIn(max = dialogMaxHeight)
            ) {
                Column(
                    Modifier.fillMaxWidth().imePadding().verticalScroll(rememberScrollState()).padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                Text(if (initial == null) "New ${feature.label} item" else "Edit ${feature.label} item", style = MaterialTheme.typography.headlineSmall)
                OutlinedTextField(title, { title = it; error = null }, label = { Text("Title") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                if (initial == null && body.isBlank() && captureTemplate != null) {
                    TextButton(onClick = { body = captureTemplate }) {
                        Text("Insert ${feature.label.lowercase()} starter prompts")
                    }
                }
                if (feature == LifelogFeature.DREAMS) {
                    Text("Dream context · optional", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                    OutlinedTextField(
                        value = dreamSleepQuality,
                        onValueChange = { dreamSleepQuality = it.filter(Char::isDigit).take(1); error = null },
                        label = { Text("Sleep quality (1–5)") },
                        supportingText = { Text("Your own rating: 1 = poor, 5 = restful. Leave blank if unsure.") },
                        modifier = Modifier.fillMaxWidth(), singleLine = true
                    )
                    OutlinedTextField(
                        value = dreamLucidity,
                        onValueChange = { dreamLucidity = it.filter(Char::isDigit).take(1); error = null },
                        label = { Text("Lucidity (1–5)") },
                        supportingText = { Text("Your own recollection: 1 = not lucid, 5 = highly lucid.") },
                        modifier = Modifier.fillMaxWidth(), singleLine = true
                    )
                }
                if (feature == LifelogFeature.MEMORIES) {
                    Text("MEMORY DETAILS · OPTIONAL", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                    OutlinedTextField(memoryPerson, { memoryPerson = it; error = null }, label = { Text("People involved") }, supportingText = { Text("A person, family member or friend") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                    OutlinedTextField(memoryPlace, { memoryPlace = it; error = null }, label = { Text("Place") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                    OutlinedTextField(memoryDate, { memoryDate = it; error = null }, label = { Text("Date remembered (YYYY-MM-DD)") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                    OutlinedTextField(memoryCollection, { memoryCollection = it; error = null }, label = { Text("Collection") }, supportingText = { Text("For example: Family, Childhood, Travel") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                }
                if (feature == LifelogFeature.BOOKMARKS) {
                    Text("LINK DETAILS", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                    OutlinedTextField(bookmarkUrl, { bookmarkUrl = it; error = null; bookmarkFetchMessage = "" }, label = { Text("Website URL (https://…)") }, supportingText = { Text("LIFELOG fetches page metadata directly from this device. Local/private network addresses are blocked.") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(onClick = {
                            if (!BookmarkCodec.isValidUrl(bookmarkUrl)) {
                                bookmarkFetchMessage = "Enter a valid HTTP or HTTPS URL first."
                            } else if (!bookmarkFetchBusy) {
                                bookmarkFetchBusy = true
                                bookmarkFetchMessage = "Fetching page details…"
                                bookmarkScope.launch {
                                    try {
                                        val fetched = fetchBookmarkPageMetadata(bookmarkUrl.trim())
                                        bookmarkPageMetadata = fetched
                                        if (fetched.title.isNotBlank() && (title.isBlank() || title == bookmarkUrl.trim())) title = fetched.title
                                        bookmarkFetchMessage = when { fetched.hasUsefulMetadata && fetched.archivedHtml.isNotBlank() -> "Page details and an offline snapshot are ready. Review before saving."; fetched.archivedHtml.isNotBlank() -> "Offline snapshot saved; this page did not provide standard preview metadata."; else -> "The page did not provide standard preview metadata." }
                                    } catch (failure: Exception) {
                                        bookmarkFetchMessage = failure.message ?: "Could not fetch page details."
                                    } finally {
                                        bookmarkFetchBusy = false
                                    }
                                }
                            }
                        }, enabled = !bookmarkFetchBusy) {
                            if (bookmarkFetchBusy) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp) else Text("Fetch page details")
                        }
                        Text("Direct fetch · no cloud proxy", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (bookmarkPageMetadata.title.isNotBlank()) Text("Page title: ${bookmarkPageMetadata.title}", style = MaterialTheme.typography.bodyMedium)
                    if (bookmarkPageMetadata.description.isNotBlank()) Text(bookmarkPageMetadata.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (bookmarkPageMetadata.imageUrl.isNotBlank()) Text("Preview image URL saved", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.secondary)
                    if (bookmarkFetchMessage.isNotBlank()) Text(bookmarkFetchMessage, style = MaterialTheme.typography.bodySmall, color = if (bookmarkFetchMessage.startsWith("Could not") || bookmarkFetchMessage.startsWith("Enter")) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.secondary)
                    OutlinedTextField(bookmarkFolder, { bookmarkFolder = it; error = null }, label = { Text("Folder / collection") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                    OutlinedTextField(bookmarkHighlights, { bookmarkHighlights = it.take(20_000) }, label = { Text("Highlighted text") }, supportingText = { Text("Paste a passage you want to remember. Up to 20,000 characters.") }, modifier = Modifier.fillMaxWidth(), minLines = 2, maxLines = 5)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = bookmarkFavorite, onCheckedChange = { bookmarkFavorite = it })
                        Text("Add to favorites")
                    }
                    Text("Page title and notes are stored locally. Automatic page metadata and offline snapshots are a follow-up integration; this form does not claim to archive a website.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (feature == LifelogFeature.LEGACY) {
                    Text("RECIPIENT & RECOVERY PLAN", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                    Text("Preparation only. LIFELOG does not verify recipients or automatically release your data.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    OutlinedTextField(legacyRecipient, { legacyRecipient = it; error = null }, label = { Text("Trusted recipient name") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                    OutlinedTextField(legacyContact, { legacyContact = it; error = null }, label = { Text("Recipient contact (email or phone)") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                    OutlinedTextField(legacyRelationship, { legacyRelationship = it; error = null }, label = { Text("Relationship") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                    OutlinedTextField(legacyInstructions, { legacyInstructions = it; error = null }, label = { Text("Private handover instructions") }, supportingText = { Text("Avoid passwords, PINs, recovery codes or plaintext secret keys.") }, modifier = Modifier.fillMaxWidth(), minLines = 3, maxLines = 6)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = legacyConsent, onCheckedChange = { legacyConsent = it })
                        Text("I have discussed this plan with the named recipient.")
                    }
                    Text("This is your checklist only; it is not verified consent or legal authorization.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                OutlinedTextField(
                    value = body,
                    onValueChange = { body = it },
                    label = { Text(when (feature) {
                        LifelogFeature.DREAMS -> "Dream narrative and details"
                        LifelogFeature.TRAVEL -> "Trip notes and itinerary"
                        LifelogFeature.MEMORIES -> "Memory description"
                        LifelogFeature.CAPSULES -> "Future message"
                        LifelogFeature.LEGACY -> "Personal instructions"
                        LifelogFeature.BOOKMARKS -> "Reading notes"
                        else -> "Details / notes"
                    }) },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 4
                )
                if (feature == LifelogFeature.TRAVEL) {
                    OutlinedTextField(
                        value = travelItineraryText,
                        onValueChange = { travelItineraryText = it; error = null },
                        label = { Text("Trip itinerary (optional)") },
                        supportingText = { Text("One stop per line: YYYY-MM-DD | HH:mm (optional) | place | note. Maximum 100 stops; sorted by date/time.") },
                        modifier = Modifier.fillMaxWidth(),
                        minLines = 3,
                        maxLines = 7
                    )
                }
                OutlinedTextField(targetDate, { targetDate = it; error = null }, label = { Text("Target date (YYYY-MM-DD, optional)") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                OutlinedTextField(status, { status = it }, label = { Text("Status") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                if (feature == LifelogFeature.TASKS) {
                    Text("TASK DETAILS", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                    Text("Priority")
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                        listOf("Low", "Normal", "High", "Urgent").forEach { priority ->
                            FilterChip(selected = taskPriority == priority, onClick = { taskPriority = priority }, label = { Text(priority) })
                        }
                    }
                    OutlinedTextField(
                        value = taskProgress,
                        onValueChange = { taskProgress = it.filter(Char::isDigit).take(3); error = null },
                        label = { Text("Progress (0–100%)") }, modifier = Modifier.fillMaxWidth(), singleLine = true
                    )
                    OutlinedTextField(
                        value = taskReminderTime,
                        onValueChange = { taskReminderTime = it.take(5); error = null },
                        label = { Text("Reminder time (HH:mm, optional)") },
                        supportingText = { Text("Schedules a private one-time Android notification for the due date and time. Allow notifications when LIFELOG asks.") },
                        modifier = Modifier.fillMaxWidth(), singleLine = true
                    )
                }
                if (feature == LifelogFeature.FINANCES) {
                    Text("TRANSACTION DETAILS", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        FilterChip(selected = moneyDirection == MoneyDirection.INCOME, onClick = { moneyDirection = MoneyDirection.INCOME }, label = { Text("Income") })
                        FilterChip(selected = moneyDirection == MoneyDirection.EXPENSE, onClick = { moneyDirection = MoneyDirection.EXPENSE }, label = { Text("Expense") })
                        FilterChip(selected = moneyDirection == MoneyDirection.BUDGET, onClick = { moneyDirection = MoneyDirection.BUDGET; if (targetDate.length >= 7) targetDate = "${targetDate.take(7)}-01" }, label = { Text("Budget") })
                    }
                    OutlinedTextField(value = moneyAmount, onValueChange = { moneyAmount = it; error = null }, label = { Text("Amount") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                    OutlinedTextField(value = moneyCurrency, onValueChange = { moneyCurrency = it.uppercase().take(3); error = null }, label = { Text("Currency code (PKR, USD…)") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                    OutlinedTextField(value = moneyCategory, onValueChange = { moneyCategory = it; error = null }, label = { Text(if (moneyDirection == MoneyDirection.BUDGET) "Budget category (overall, food, bills…)" else "Category (food, bills, salary…)") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                    if (moneyDirection == MoneyDirection.BUDGET) Text("Add a budget amount for a month. Expenses recorded in that month are compared with this budget.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (feature == LifelogFeature.GOALS) {
                    OutlinedTextField(
                        value = goalProgress,
                        onValueChange = { value -> goalProgress = value.filter(Char::isDigit).take(3) },
                        label = { Text("Goal progress (0–100%, optional)") },
                        supportingText = { Text("Track a goal's completion percentage. Leave blank if not applicable.") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true
                    )
                    OutlinedTextField(
                        habitDays,
                        { habitDays = it.uppercase().filter { ch -> ch.isLetter() || ch == ',' || ch.isWhitespace() } },
                        label = { Text("Habit schedule (Mon, Wed, Fri; blank = every day)") },
                        supportingText = { Text("Use weekday abbreviations separated by commas.") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = habitReminderTime,
                        onValueChange = { habitReminderTime = it.take(5); error = null },
                        label = { Text("Habit reminder time (HH:mm, optional)") },
                        supportingText = { Text("24-hour local time, for example 07:30. Leave blank to disable this habit reminder.") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = milestoneText,
                        onValueChange = { milestoneText = it; error = null },
                        label = { Text("Goal milestones (optional)") },
                        supportingText = { Text("One per line: YYYY-MM-DD | title | done or todo. Maximum 50.") },
                        modifier = Modifier.fillMaxWidth(),
                        minLines = 3,
                        maxLines = 6
                    )
                }
                OutlinedTextField(tags, { tags = it }, label = { Text("Tags (comma separated)") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDismiss) { Text("Cancel") }
                    Button(onClick = {
                        when {
                            title.isBlank() -> error = "Enter a title."
                            status.isBlank() -> error = "Enter a status."
                            feature == LifelogFeature.BOOKMARKS && !BookmarkCodec.isValidUrl(bookmarkUrl) -> error = "Enter a valid absolute HTTP or HTTPS URL."
                            feature == LifelogFeature.BOOKMARKS && (bookmarkFolder.trim().length > 60 || ',' in bookmarkFolder) -> error = "Folder names must be 60 characters or fewer and cannot contain commas."
                            feature == LifelogFeature.TASKS && (taskProgress.toIntOrNull() == null || taskProgress.toInt() !in 0..100) -> error = "Task progress must be between 0 and 100."
                            feature == LifelogFeature.TASKS && taskReminderTime.isNotBlank() && !taskReminderTime.matches(Regex("^(?:[01]\\d|2[0-3]):[0-5]\\d$")) -> error = "Use a valid 24-hour reminder time such as 08:30."
                            feature == LifelogFeature.FINANCES && runCatching { parseMoneyMinorUnits(moneyAmount) }.isFailure -> error = runCatching { parseMoneyMinorUnits(moneyAmount) }.exceptionOrNull()?.message ?: "Enter a valid amount."
                            feature == LifelogFeature.FINANCES && !moneyCurrency.matches(Regex("^[A-Z]{3}$")) -> error = "Currency must be a three-letter code."
                            feature == LifelogFeature.FINANCES && moneyCategory.isBlank() -> error = "Enter a transaction category."
                            feature == LifelogFeature.FINANCES && moneyDirection == MoneyDirection.BUDGET && (!targetDate.matches(Regex("^\\d{4}-\\d{2}-01$")) || targetDate.substring(5, 7).toIntOrNull()?.let { it !in 1..12 } != false) -> error = "Set the budget month start using a valid YYYY-MM-01 date."
                            feature == LifelogFeature.GOALS && goalProgress.isNotBlank() && (goalProgress.toIntOrNull() == null || goalProgress.toInt() !in 0..100) -> error = "Goal progress must be between 0 and 100."
                            targetDate.isNotBlank() && !targetDate.matches(Regex("\\d{4}-\\d{2}-\\d{2}")) -> error = "Use YYYY-MM-DD for the target date."
                            habitDays.isNotBlank() && habitDays.split(',').any { it.trim().uppercase() !in setOf("MON", "TUE", "WED", "THU", "FRI", "SAT", "SUN") } ->
                                error = "Use only Mon, Tue, Wed, Thu, Fri, Sat or Sun."
                            habitReminderTime.isNotBlank() && !habitReminderTime.matches(Regex("^(?:[01]\\d|2[0-3]):[0-5]\\d$")) -> error = "Use a valid 24-hour time such as 07:30."
                            feature == LifelogFeature.DREAMS && dreamSleepQuality.isNotBlank() && dreamSleepQuality !in listOf("1", "2", "3", "4", "5") -> error = "Sleep quality must be from 1 to 5."
                            feature == LifelogFeature.DREAMS && dreamLucidity.isNotBlank() && dreamLucidity !in listOf("1", "2", "3", "4", "5") -> error = "Lucidity must be from 1 to 5."
                            feature == LifelogFeature.MEMORIES && memoryDate.isNotBlank() && runCatching { kotlinx.datetime.LocalDate.parse(memoryDate.trim()) }.isFailure -> error = "Remembered date must be a valid YYYY-MM-DD date."
                            feature == LifelogFeature.MEMORIES && memoryPerson.length > 100 -> error = "Person must be 100 characters or fewer."
                            feature == LifelogFeature.MEMORIES && memoryPlace.length > 120 -> error = "Place must be 120 characters or fewer."
                            feature == LifelogFeature.MEMORIES && memoryCollection.length > 60 -> error = "Collection must be 60 characters or fewer."
                            else -> {
                                val taskProgressTag = if (feature == LifelogFeature.TASKS && taskProgress.toIntOrNull() in 1..99) "task-progress:${taskProgress.toInt()}" else null
                                val taskPriorityTag = if (feature == LifelogFeature.TASKS) "task-priority:$taskPriority" else null
                                val taskReminderTag = taskReminderTime.takeIf { feature == LifelogFeature.TASKS && it.isNotBlank() }?.let { "task-reminder-time:$it" }
                                val moneyTags = if (feature == LifelogFeature.FINANCES) runCatching {
                                    encodeMoneyMetadata(moneyAmount, moneyCurrency, moneyDirection, moneyCategory)
                                }.getOrElse { error = it.message ?: "Check transaction details."; return@Button } else emptyList()
                                val scheduleTag = habitDays.split(',').map { it.trim().uppercase() }.filter { it.isNotBlank() }.distinct()
                                    .takeIf { it.isNotEmpty() }?.joinToString("+", prefix = "habit-days:")
                                val reminderTag = habitReminderTime.takeIf { it.isNotBlank() }?.let { "habit-reminder:$it" }
                                val progressTag = goalProgress.toIntOrNull()?.let { "goal-progress:$it" }
                                val dreamSleepTag = dreamSleepQuality.toIntOrNull()?.let { "dream-sleep-quality:$it" }
                                val dreamLucidityTag = dreamLucidity.toIntOrNull()?.let { "dream-lucidity:$it" }
                                val memoryMetadataTags = if (feature == LifelogFeature.MEMORIES) {
                                    listOfNotNull(
                                        memoryPerson.trim().takeIf { it.isNotEmpty() }?.let { "memory-person:$it" },
                                        memoryPlace.trim().takeIf { it.isNotEmpty() }?.let { "memory-place:$it" },
                                        memoryDate.trim().takeIf { it.isNotEmpty() }?.let { "memory-date:$it" },
                                        memoryCollection.trim().takeIf { it.isNotEmpty() }?.let { "memory-collection:$it" }
                                    )
                                } else emptyList()
                                val milestoneTag = runCatching {
                                    FeatureWorkspaceAnalytics.encodeGoalMilestones(
                                        FeatureWorkspaceAnalytics.parseGoalMilestoneEditor(milestoneText)
                                    )
                                }.getOrElse { error = it.message ?: "Check milestone format."; null }
                                if (milestoneText.isNotBlank() && milestoneTag == null) return@Button
                                val reservedTags = listOfNotNull(taskProgressTag, taskPriorityTag, taskReminderTag) + moneyTags +
                                    listOfNotNull(scheduleTag, reminderTag, progressTag, milestoneTag, dreamSleepTag, dreamLucidityTag) + memoryMetadataTags
                                val userTags = tags.split(',').map { it.trim() }.filter { it.isNotEmpty() }
                                // Keep validated feature metadata ahead of free-form tags so the 30-tag limit cannot silently drop settings.
                                val savedTags = (reservedTags + userTags).distinct().take(30)
                                val savedBody = if (feature == LifelogFeature.TRAVEL) {
                                    runCatching {
                                        FeatureWorkspaceAnalytics.travelBodyWithItinerary(
                                            body,
                                            FeatureWorkspaceAnalytics.parseTravelItineraryEditor(travelItineraryText)
                                        )
                                    }.getOrElse { error = it.message ?: "Check itinerary format."; return@Button }
                                } else body
                                val effectiveStatus = if (feature == LifelogFeature.TASKS) when (taskProgress.toIntOrNull()) { 100 -> "DONE"; else -> if (status.uppercase() in setOf("DONE", "COMPLETED", "COMPLETE")) "OPEN" else status.trim() } else status.trim()
                                val finalBody = if (feature == LifelogFeature.LEGACY) runCatching {
                                    LegacyPlanCodec.encodeBody(
                                        savedBody,
                                        LegacyPlan(legacyRecipient, legacyContact, legacyRelationship, legacyInstructions, legacyConsent)
                                    )
                                }.getOrElse { error = it.message ?: "Check the legacy plan."; return@Button } else savedBody
                                val finalBookmark = if (feature == LifelogFeature.BOOKMARKS) runCatching {
                                    val draft = FeatureRecord(
                                        id = initial?.id ?: "bookmark-draft",
                                        feature = LifelogFeature.BOOKMARKS,
                                        title = title.trim(),
                                        createdAt = initial?.createdAt ?: Clock.System.now(),
                                        tags = savedTags.filterNot { it.startsWith("bookmark-folder:") || it == "bookmark-favorite" }
                                    )
                                    BookmarkCodec.write(
                                        draft,
                                        BookmarkMetadata(
                                            url = bookmarkUrl,
                                            folder = bookmarkFolder,
                                            favorite = bookmarkFavorite,
                                            pageTitle = bookmarkPageMetadata.title,
                                            description = bookmarkPageMetadata.description,
                                            imageUrl = bookmarkPageMetadata.imageUrl,
                                            siteName = bookmarkPageMetadata.siteName,
                                            archivedHtml = bookmarkPageMetadata.archivedHtml,
                                            highlights = bookmarkHighlights
                                        ),
                                        savedBody
                                    )
                                }.getOrElse { error = it.message ?: "Check bookmark details."; return@Button } else null
                                val preservedAttachmentTags = initial?.tags?.filter { it.startsWith("bookmark-attachment-v1:") }.orEmpty()
                                val finalTags = ((finalBookmark?.tags ?: savedTags) + preservedAttachmentTags).distinct().take(30)
                                onSave(title.trim(), finalBookmark?.body ?: finalBody, targetDate.trim(), effectiveStatus, finalTags.joinToString(", "))
                            }
                        }
                    }) { Text("Save") }
                }
                }
            }
        }
    }
}


@Composable
private fun OcrResultDialog(
    text: String?,
    status: String,
    busy: Boolean,
    onDismiss: () -> Unit,
    onUseText: (String) -> Unit
) {
    Dialog(onDismissRequest = onDismiss) {
        Surface(shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Document text recognition", style = MaterialTheme.typography.headlineSmall)
                Text(status, style = MaterialTheme.typography.bodySmall, color = if (text.isNullOrBlank() && !busy) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                if (!text.isNullOrBlank()) {
                    OutlinedTextField(value = text, onValueChange = {}, readOnly = true, modifier = Modifier.fillMaxWidth().heightIn(min = 140.dp, max = 360.dp), label = { Text("Recognized text") })
                    Text("Check names, numbers and punctuation before saving. OCR can make mistakes.", style = MaterialTheme.typography.labelSmall)
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDismiss) { Text("Close") }
                    if (!text.isNullOrBlank()) Button(onClick = { onUseText(text) }) { Text("Add to diary") }
                }
            }
        }
    }
}

@Composable
private fun VaultGate(
    configured: Boolean,
    hasRecoveryCredential: Boolean,
    busy: Boolean,
    message: String?,
    biometricAvailable: Boolean,
    biometricEnrolled: Boolean,
    onBiometricUnlock: () -> Unit,
    onSubmit: (CharArray) -> Unit,
    onCancelSetup: () -> Unit,
    onRecoverySubmit: (CharArray) -> Unit
) {
    var passphrase by remember(configured) { mutableStateOf("") }
    var recoveryKey by remember(configured) { mutableStateOf("") }
    var useRecoveryKey by remember(configured) { mutableStateOf(false) }
    var confirmation by remember(configured) { mutableStateOf("") }
    Box(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).padding(20.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            shape = RoundedCornerShape(32.dp), color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp,
            border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.24f)),
            modifier = Modifier.fillMaxWidth().widthIn(max = 480.dp)
        ) {
            Column(
                Modifier.fillMaxWidth().heightIn(max = 760.dp).verticalScroll(rememberScrollState()).padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(13.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Surface(shape = RoundedCornerShape(22.dp), color = MaterialTheme.colorScheme.primaryContainer) {
                    Text("✦", modifier = Modifier.padding(horizontal = 24.dp, vertical = 16.dp), color = MaterialTheme.colorScheme.onPrimaryContainer, style = MaterialTheme.typography.headlineLarge)
                }
                Text("LIFELOG", style = MaterialTheme.typography.headlineLarge, color = MaterialTheme.colorScheme.primary)
                Text(if (configured) "Welcome back to your space" else "Create your private space", style = MaterialTheme.typography.headlineSmall)
                Text(
                    if (configured) "Your memories are encrypted on this device. Unlock your vault to continue."
                    else "Set a strong passphrase to protect your journal and personal workspaces.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Surface(shape = RoundedCornerShape(50.dp), color = MaterialTheme.colorScheme.secondaryContainer) {
                    Text(
                        if (configured) "●  ENCRYPTED VAULT" else "●  ENCRYPTION SETUP",
                        modifier = Modifier.padding(horizontal = 13.dp, vertical = 7.dp),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                }
        if (configured && useRecoveryKey && hasRecoveryCredential) {
            OutlinedTextField(
                value = recoveryKey,
                onValueChange = { recoveryKey = it.filter { ch -> ch.isLetterOrDigit() }.take(64) },
                label = { Text("64-character recovery key") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                enabled = !busy
            )
        } else OutlinedTextField(
            value = passphrase,
            onValueChange = { passphrase = it },
            label = { Text("Vault passphrase") },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
            enabled = !busy
        )
        if (!configured) {
            OutlinedTextField(
                value = confirmation,
                onValueChange = { confirmation = it },
                label = { Text("Confirm passphrase") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                enabled = !busy
            )
        }
        if (message != null) Text(message, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        Spacer(Modifier.height(12.dp))
        if (configured && biometricAvailable && biometricEnrolled) {
            OutlinedButton(onClick = onBiometricUnlock, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                Text("Unlock with biometrics")
            }
        }
        if (configured && hasRecoveryCredential) {
            TextButton(onClick = { useRecoveryKey = !useRecoveryKey; passphrase = ""; recoveryKey = "" }, enabled = !busy) {
                Text(if (useRecoveryKey) "Use vault passphrase instead" else "Unlock with recovery key")
            }
        }
        if (configured && useRecoveryKey && hasRecoveryCredential) {
            Button(
                enabled = !busy && recoveryKey.length == 64,
                onClick = {
                    val chars = recoveryKey.toCharArray()
                    recoveryKey = ""
                    onRecoverySubmit(chars)
                },
                modifier = Modifier.fillMaxWidth()
            ) { Text(if (busy) "Please wait…" else "Recover LIFELOG vault") }
        } else Button(
            enabled = !busy && passphrase.isNotEmpty() && (configured || confirmation == passphrase),
            onClick = {
                val chars = passphrase.toCharArray()
                passphrase = ""
                confirmation = ""
                onSubmit(chars)
            },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(if (busy) "Please wait…" else if (configured) "Unlock LIFELOG" else "Create encrypted vault")
        }
        if (!configured) {
            Text(
                "Existing local records will be migrated incrementally after vault creation. Keep your passphrase safe and make a separate backup of important records before migration.",
                style = MaterialTheme.typography.bodySmall
            )
            TextButton(onClick = onCancelSetup, enabled = !busy) { Text("Not now — continue without vault") }
        }
            }
        }
    }
}

@Composable
private fun SettingsScreen(
    motionEnabled: Boolean, setMotionEnabled: (Boolean) -> Unit,
    compact: Boolean, setCompact: (Boolean) -> Unit,
    textSizePercent: Int, setTextSizePercent: (Int) -> Unit,
    accentTheme: String, setAccentTheme: (String) -> Unit,
    autoLockMinutes: Int, setAutoLockMinutes: (Int) -> Unit,
    ocrEnabled: Boolean, setOcrEnabled: (Boolean) -> Unit,
    ocrAvailable: Boolean, urduOcrModelControlsEnabled: Boolean,
    urduOcrModelInstalled: Boolean, onDownloadOcrModel: () -> Unit, onDeleteOcrModel: () -> Unit,
    settingsMessage: String?,
    demoDataStatus: String?, demoDataEnabled: Boolean,
    onLoadDemoData: () -> Unit, onRemoveDemoData: () -> Unit,
    onOpenSyncCenter: () -> Unit,
    onOpenSyncOptions: () -> Unit,
    vaultConfigured: Boolean,
    onChangeVaultPassphrase: () -> Unit,
    hasRecoveryCredential: Boolean,
    recoveryCredentialDisplay: String?,
    onCreateRecoveryCredential: () -> Unit,
    onDismissRecoveryCredential: () -> Unit,
    onRemoveRecoveryCredential: () -> Unit,
    vaultIntegrityReport: app.lifelog.security.VaultIntegrityReport?,
    vaultIntegrityBusy: Boolean,
    onRunVaultIntegrityAudit: () -> Unit,
    backupStatus: String,
    attachmentStorageStatus: String?,
    attachmentStorageAvailable: Boolean,
    attachmentLibraryAvailable: Boolean,
    attachmentLibraryLoading: Boolean,
    onManageAttachmentStorage: () -> Unit,
    onOpenAttachmentLibrary: () -> Unit,
    onExportBackup: () -> Unit,
    onImportBackup: () -> Unit,
    onVerifyBackup: () -> Unit,
    biometricAvailable: Boolean,
    biometricEnrolled: Boolean,
    reminderSupported: Boolean,
    notificationPermissionGranted: Boolean,
    onRequestNotificationPermission: () -> Unit,
    onOpenNotificationSettings: () -> Unit,
    onTestDailyReminder: () -> Unit,
    dailyReminderEnabled: Boolean,
    onDailyReminderEnabledChange: (Boolean) -> Unit,
    dailyReminderTime: String,
    screenProtectionEnabled: Boolean,
    onScreenProtectionChange: (Boolean) -> Unit,
    onDailyReminderTimeChange: (String) -> Unit,
    onEnableBiometric: () -> Unit,
    onDisableBiometric: () -> Unit
 ) {
    var confirmRecoveryRemoval by remember { mutableStateOf(false) }
    var settingsSearch by remember { mutableStateOf("") }
    fun matchesSettingsSearch(vararg terms: String): Boolean =
        settingsSearch.isBlank() || terms.any { it.contains(settingsSearch.trim(), ignoreCase = true) }
    val showPrivacy = matchesSettingsSearch("privacy", "security", "vault", "passphrase", "biometric", "recovery", "auto lock", "attachments", "screen protection", "integrity", "audit", "sample", "demo", "example data")
    val showOcr = matchesSettingsSearch("ocr", "recognition", "urdu", "model", "document", "scan", "language script")
    val showSync = matchesSettingsSearch("sync", "pairing", "wifi", "bluetooth", "device", "transfer", "automatic sync")
    val showExperience = matchesSettingsSearch("experience", "reminder", "notification", "motion", "animation", "compact", "layout", "accent", "colour", "color", "appearance", "language", "backup", "restore", "legacy", "analytics", "text size", "font", "accessibility")

    if (confirmRecoveryRemoval) {
        AlertDialog(
            onDismissRequest = { confirmRecoveryRemoval = false },
            title = { Text("Remove recovery key?") },
            text = { Text("This removes the recovery-key wrapper stored on this device. It does not delete diary records or change your vault passphrase. The recovery key will no longer unlock this vault.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmRecoveryRemoval = false
                    onRemoveRecoveryCredential()
                }) { Text("Remove recovery key") }
            },
            dismissButton = {
                TextButton(onClick = { confirmRecoveryRemoval = false }) { Text("Cancel") }
            }
        )
    }

    if (recoveryCredentialDisplay != null) {
        AlertDialog(
            onDismissRequest = onDismissRecoveryCredential,
            title = { Text("Save your LIFELOG recovery key") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("This key is shown only now. Copy it exactly and store it offline, separately from this device. It can unlock this vault while its local recovery envelope is still available. Anyone with both the key and envelope can unlock your vault.")
                    SelectionContainer {
                        Text(
                            recoveryCredentialDisplay,
                            style = MaterialTheme.typography.titleMedium,
                            fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace
                        )
                    }
                    Text("Generating another key later will invalidate this one. This is not a substitute for an encrypted backup: if the device and its local recovery envelope are lost, this key alone cannot restore your records.")
                }
            },
            confirmButton = {
                Button(onClick = onDismissRecoveryCredential) { Text("I saved it") }
            }
        )
    }
    LazyColumn(contentPadding = PaddingValues(horizontal = 20.dp, vertical = 18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text("Make LIFELOG yours", style = MaterialTheme.typography.headlineMedium)
                Text(
                    "Privacy, appearance and the way your spaces work.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        item {
            OutlinedTextField(
                value = settingsSearch,
                onValueChange = { settingsSearch = it },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                label = { Text("Search settings") },
                placeholder = { Text("Try “backup”, “reminder” or “privacy”") },
                trailingIcon = {
                    if (settingsSearch.isNotEmpty()) {
                        TextButton(onClick = { settingsSearch = "" }) { Text("Clear") }
                    }
                }
            )
        }
        if (settingsSearch.isNotBlank() && !showPrivacy && !showOcr && !showSync && !showExperience) {
            item { Text("No settings categories match “$settingsSearch”. Try another keyword.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        settingsMessage?.let { message -> item { Text(message, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) } }
        if (showPrivacy) {
        item { Text("Privacy & security", style = MaterialTheme.typography.titleLarge) }
        item {
            Card(shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Sample data", style = MaterialTheme.typography.titleMedium)
                    Text("Load five clearly labelled example journal entries to explore the mood calendar and insights. Sample entries are saved locally like normal diary entries; remove them here at any time. No real records are overwritten.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    demoDataStatus?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary) }
                    Button(onClick = onLoadDemoData, enabled = demoDataEnabled, modifier = Modifier.fillMaxWidth()) { Text("Load sample data") }
                    OutlinedButton(onClick = onRemoveDemoData, enabled = demoDataEnabled, modifier = Modifier.fillMaxWidth()) { Text("Remove sample data") }
                    if (!demoDataEnabled) Text("Unlock your vault to manage sample data.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
                }
            }
        }
        item { SettingToggle("Protect app preview & screenshots", "Block screenshots, screen recording and the recent-apps preview while enabled. Some Android capture and accessibility workflows may be restricted.", screenProtectionEnabled, onScreenProtectionChange) }
        if (vaultConfigured) {
            item {
                SettingRow(
                    "Biometric unlock",
                    if (biometricEnrolled) "Enabled: Android Keystore protects a separate copy of the vault key. Your vault passphrase remains the recovery method."
                    else if (biometricAvailable) "Available: enable strong biometric authentication for faster vault unlock."
                    else "Unavailable: this device has no enrolled strong biometric. Passphrase unlock remains available."
                )
            }
            if (biometricEnrolled) {
                item { OutlinedButton(onClick = onDisableBiometric, modifier = Modifier.fillMaxWidth()) { Text("Disable biometric unlock") } }
            } else {
                item { OutlinedButton(onClick = onEnableBiometric, enabled = biometricAvailable, modifier = Modifier.fillMaxWidth()) { Text("Enable biometric unlock") } }
            }
            item { SettingChoice("Automatic lock", "Lock the vault after inactivity. Android also locks when the app leaves the foreground.", autoLockMinutes, listOf(1, 5, 10, 15, 30, 60), setAutoLockMinutes) }
        }
        if (vaultConfigured) {
            item { SettingRow("Encrypted vault", "Active: diary and workspace record payloads use AES-256-GCM. Record IDs and timestamps remain visible.") }
            item {
                Card(shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Vault integrity check", style = MaterialTheme.typography.titleMedium)
                        Text("Read-only check of every stored diary and workspace payload. It detects plaintext rows and encrypted records that fail authentication or decoding. It never repairs or deletes data.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        vaultIntegrityReport?.let { report ->
                            Text(if (report.isComplete) "All ${report.totalEntries + report.totalFeatureRecords} records passed the encrypted-payload check." else "Attention required: the audit found records that are plaintext or could not be authenticated.", color = if (report.isComplete) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                            Text("Diary: ${report.validEncryptedEntries} valid · ${report.plaintextEntries} plaintext · ${report.invalidEncryptedEntries} invalid", style = MaterialTheme.typography.bodySmall)
                            Text("Workspace: ${report.validEncryptedFeatureRecords} valid · ${report.plaintextFeatureRecords} plaintext · ${report.invalidEncryptedFeatureRecords} invalid", style = MaterialTheme.typography.bodySmall)
                        }
                        OutlinedButton(onClick = onRunVaultIntegrityAudit, enabled = attachmentStorageAvailable && !vaultIntegrityBusy, modifier = Modifier.fillMaxWidth()) {
                            Text(if (vaultIntegrityBusy) "Checking records…" else if (vaultIntegrityReport == null) "Run integrity check" else "Run check again")
                        }
                    }
                }
            }
            item { OutlinedButton(onClick = onChangeVaultPassphrase, modifier = Modifier.fillMaxWidth()) { Text("Change vault passphrase") } }
            item { SettingRow("Encrypted attachment storage", attachmentStorageStatus ?: "Files stay encrypted in app-private storage. Check usage and safely remove stale orphan files.") }
            if (attachmentLibraryAvailable) item { OutlinedButton(onClick = onOpenAttachmentLibrary, enabled = attachmentStorageAvailable && !attachmentLibraryLoading, modifier = Modifier.fillMaxWidth()) { Text(if (attachmentLibraryLoading) "Loading attachment library…" else "Open attachment library") } }
            item { OutlinedButton(onClick = onManageAttachmentStorage, enabled = attachmentStorageAvailable, modifier = Modifier.fillMaxWidth()) { Text("Inspect & repair attachment storage") } }
            item {
                SettingRow("Vault recovery key", if (hasRecoveryCredential) "Configured on this device. Keep the key offline and separate. It helps if you forget the passphrase while this device and its local vault data remain available; it is not a replacement for encrypted backups. A replacement invalidates the previous key." else "Not configured. Create a separate 256-bit key for passphrase recovery on this device.")
            }
            item { OutlinedButton(onClick = onCreateRecoveryCredential, modifier = Modifier.fillMaxWidth()) { Text(if (hasRecoveryCredential) "Generate replacement recovery key" else "Generate recovery key") } }
            if (hasRecoveryCredential) {
                item {
                    OutlinedButton(
                        onClick = { confirmRecoveryRemoval = true },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Remove recovery key") }
                }
            }
        } else {
            item { SettingRow("Encrypted vault", "Off. Your diary stays local but is not encrypted with a vault passphrase. You can enable encryption later; existing records will be migrated.") }
            item { OutlinedButton(onClick = onChangeVaultPassphrase, modifier = Modifier.fillMaxWidth()) { Text("Enable encrypted vault") } }
            item { SettingRow("Attachments", "Encrypted attachments, voice notes and video imports require the vault to be enabled.") }
        }
        }
        if (showOcr) {
        item { Text("OCR models", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(top = 10.dp)) }
        item { SettingToggle("Enable OCR", "Turn document recognition on or off. Disabled OCR cannot start image recognition.", ocrEnabled, setOcrEnabled) }
        item { SettingRow("Model availability", if (ocrAvailable) "OCR runtime is available on this device. Android uses bundled offline ML Kit models; Windows uses Xiaomi-OCR-0 through local Ollama." else "OCR runtime is unavailable on this platform.") }
        if (urduOcrModelControlsEnabled) {
            item {
                SettingRow("Optional Urdu OCR model", if (urduOcrModelInstalled) "Installed and integrity-verified. Urdu recognition works offline; model size is about 1.4 MB." else "Not installed. Download is optional and requires internet once; recognition is offline afterward.")
            }
            item {
                if (urduOcrModelInstalled) {
                    OutlinedButton(onClick = onDeleteOcrModel, modifier = Modifier.fillMaxWidth()) { Text("Remove Urdu OCR model") }
                } else {
                    OutlinedButton(onClick = onDownloadOcrModel, enabled = ocrAvailable, modifier = Modifier.fillMaxWidth()) { Text("Download Urdu OCR model · 1.4 MB") }
                }
            }
        } else {
            item { SettingRow("Desktop OCR model", if (ocrAvailable) "Xiaomi-OCR-0 uses the local Ollama model store on this computer." else "Desktop OCR runtime is unavailable.") }
            item { OutlinedButton(onClick = onDownloadOcrModel, enabled = ocrAvailable, modifier = Modifier.fillMaxWidth()) { Text("Download / manage desktop OCR model") } }
        }
        item {
            SettingRow(
                "Available OCR scripts",
                if (urduOcrModelControlsEnabled) "Android scripts: Latin, Devanagari, Chinese, Japanese, Korean and optional Urdu (Tesseract). Nastaliq handwriting and low-quality scans may still be inaccurate." else "Desktop document OCR uses Xiaomi-OCR-0 through local Ollama; the Android ML Kit script selector is not used on desktop."
            )
        }
        item {
            Text(
                if (urduOcrModelControlsEnabled) "Bundled ML Kit engines work offline without downloads. Urdu uses an optional 1.4 MB Tesseract language file; LIFELOG verifies its upstream Git blob hash before installing it in private app storage." else "Desktop OCR runs with Xiaomi-OCR-0 through the local Ollama model store; model files are managed separately from the Android app.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        }
        if (showSync) {
        item { Text("Sync", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(top = 10.dp)) }
        item {
            Card(shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Sync Center", style = MaterialTheme.typography.titleMedium)
                    Text("Pair Android devices with a QR code or a high-entropy manual pairing code.", style = MaterialTheme.typography.bodySmall)
                    Button(onClick = onOpenSyncCenter, modifier = Modifier.fillMaxWidth()) { Text("Open device pairing") }
                    OutlinedButton(onClick = onOpenSyncOptions, modifier = Modifier.fillMaxWidth()) { Text("Sync methods & selected data") }
                }
            }
        }
        item { SettingRow("Automatic sync", "Configure sync interval, Wi-Fi/charging conditions and launch checks in Sync options. The scheduler will activate after authenticated pairing is complete.") }
        item { SettingRow("Wi-Fi hotspot", "Experimental Android-to-Android Wi-Fi sync now includes authenticated pairing, two-device approval and encrypted additive archive import. Real-device testing is still required.") }
        item { SettingRow("Bluetooth transport", "Bluetooth Classic transfer is not active yet. USB is intentionally not offered as a sync transport; use encrypted backup and restore for file-based migration.") }
        }
        if (showExperience) {
        item { Text("Experience", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(top = 10.dp)) }
        if (reminderSupported) {
            item { SettingToggle("Daily diary reminder", "Receive one private reminder each day at the selected local time. No diary content is included in the notification.", dailyReminderEnabled, onDailyReminderEnabledChange) }
        } else {
            item { SettingRow("Daily diary reminder", "System notifications are currently supported by the Android app only.") }
        }
        if (reminderSupported && dailyReminderEnabled) {
            item { SettingTimeChoice("Reminder time", dailyReminderTime, onDailyReminderTimeChange) }
        }
        if (reminderSupported) {
            item {
                OutlinedButton(
                    onClick = onTestDailyReminder,
                    enabled = notificationPermissionGranted,
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Send test reminder") }
            }
        }
        if (reminderSupported && dailyReminderEnabled) {
            if (!notificationPermissionGranted) {
                item { SettingRow("Notification permission", "Android requires your approval before LIFELOG can show reminders. You can change this later in Android Settings.") }
                item { OutlinedButton(onClick = onRequestNotificationPermission, modifier = Modifier.fillMaxWidth()) { Text("Allow notifications") } }
                item { TextButton(onClick = onOpenNotificationSettings, modifier = Modifier.fillMaxWidth()) { Text("Open Android notification settings") } }
            } else {
                item { SettingRow("Notification permission", "Allowed. LIFELOG schedules an inexact daily reminder and restores it after device restart.") }
            }
        }
        item { SettingToggle("Motion & transitions", "Spring animations and animated layout changes", motionEnabled, setMotionEnabled) }
        item { SettingToggle("Compact layout", "Reduce spacing in the journal", compact, setCompact) }
        item { TextScaleChoice(textSizePercent, setTextSizePercent) }
        item { Text("Accent colour", style = MaterialTheme.typography.titleMedium) }
        item { AccentThemeChoice(accentTheme, setAccentTheme) }
        item { SettingRow("Appearance", "Use the Light / Dark control in the header. Accent colour applies across the app.") }
        item { SettingRow("Language", "System language • localization pending") }
        item {
            Card(shape = RoundedCornerShape(16.dp)) {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Encrypted backup", style = MaterialTheme.typography.titleMedium)
                    Text("Export all diary and workspace records into a passphrase-encrypted archive. Restore adds new records only; conflicting IDs are reported and never overwritten.", style = MaterialTheme.typography.bodySmall)
                    if (backupStatus.isNotBlank()) Text(backupStatus, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                    Button(onClick = onExportBackup, modifier = Modifier.fillMaxWidth()) { Text("Create encrypted backup") }
                    OutlinedButton(onClick = onImportBackup, modifier = Modifier.fillMaxWidth()) { Text("Restore encrypted backup") }
                    TextButton(onClick = onVerifyBackup, modifier = Modifier.fillMaxWidth()) { Text("Verify backup file (no restore)") }
                }
            }
        }
        item { SettingRow("Digital legacy", "Trusted recipient workflow pending") }
        item { SettingRow("Analytics", "No analytics SDK or telemetry is included in this build.") }
        item { Text("LIFELOG prototype · no advertising SDK · no mandatory subscription · OCR is optional and runs locally.", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(vertical = 12.dp)) }
        }
    }
}

@Composable
private fun AccentThemeChoice(selected: String, onChange: (String) -> Unit) {
    val choices = listOf("FOREST" to "Forest", "OCEAN" to "Ocean", "VIOLET" to "Violet", "SUNSET" to "Sunset", "EMERALD" to "Emerald", "ROSE" to "Rose", "AMBER" to "Amber", "CYAN" to "Cyan", "INDIGO" to "Indigo")
    Card(shape = RoundedCornerShape(20.dp)) {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Choose your colour identity", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                choices.forEach { (key, label) ->
                    FilterChip(selected = selected == key, onClick = { onChange(key) }, leadingIcon = { Box(Modifier.size(12.dp).background(when (key) { "OCEAN" -> androidx.compose.ui.graphics.Color(0xFF397D9B); "VIOLET" -> androidx.compose.ui.graphics.Color(0xFF7656A6); "SUNSET" -> androidx.compose.ui.graphics.Color(0xFFB45D43); "EMERALD" -> androidx.compose.ui.graphics.Color(0xFF16856B); "ROSE" -> androidx.compose.ui.graphics.Color(0xFFB64F70); "AMBER" -> androidx.compose.ui.graphics.Color(0xFF9A6A18); "CYAN" -> androidx.compose.ui.graphics.Color(0xFF087E91); "INDIGO" -> androidx.compose.ui.graphics.Color(0xFF515FAD); else -> androidx.compose.ui.graphics.Color(0xFF426B58) }, RoundedCornerShape(50))) }, label = { Text(label) })
                }
            }
        }
    }
}

@Composable
private fun SettingToggle(title: String, detail: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    val motionEnabled = LocalLifelogMotion.current
    Card(
        shape = RoundedCornerShape(23.dp),
        border = androidx.compose.foundation.BorderStroke(
            1.dp,
            MaterialTheme.colorScheme.outline.copy(alpha = 0.16f)
        ),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier.animateContentSize(
            animationSpec = if (motionEnabled) spring(
                dampingRatio = Spring.DampingRatioNoBouncy,
                stiffness = Spring.StiffnessMediumLow
            ) else snap()
        )
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 17.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.width(12.dp))
            Switch(checked = checked, onCheckedChange = onChange)
        }
    }
}

@Composable
private fun OcrScriptSelector(selected: String, onChange: (String) -> Unit, allowUrdu: Boolean) {
    val options = buildList {
        add("LATIN" to "Latin · English and European languages")
        add("DEVANAGARI" to "Devanagari · Hindi")
        add("CHINESE" to "Chinese")
        add("JAPANESE" to "Japanese")
        add("KOREAN" to "Korean")
        if (allowUrdu) add("URDU" to "Urdu · optional offline model")
    }
    var expanded by remember { mutableStateOf(false) }
    val selectedLabel = options.firstOrNull { it.first == selected }?.second ?: options.first().second
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("OCR script", style = MaterialTheme.typography.labelLarge)
        Spacer(Modifier.width(8.dp))
        Box {
            OutlinedButton(onClick = { expanded = true }) { Text(selectedLabel) }
            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                options.forEach { (code, label) ->
                    DropdownMenuItem(
                        text = { Text(label) },
                        onClick = {
                            expanded = false
                            onChange(code)
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun SettingTimeChoice(title: String, selectedTime: String, onChange: (String) -> Unit) {
    val motionEnabled = LocalLifelogMotion.current
    // Offer the full day in 15-minute increments; Android accepts any valid HH:mm time.
    val options = (0 until 96).map { quarterHour ->
        val hour = quarterHour / 4
        val minute = ((quarterHour % 4) * 15).toString().padStart(2, '0')
        "${hour.toString().padStart(2, '0')}:$minute"
    }
    var expanded by remember { mutableStateOf(false) }
    Card(
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier.animateContentSize(
            animationSpec = if (motionEnabled) spring(
                dampingRatio = Spring.DampingRatioNoBouncy,
                stiffness = Spring.StiffnessMediumLow
            ) else snap()
        )
    ) {
        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text("Device local time · 15-minute increments", style = MaterialTheme.typography.bodySmall)
            }
            Box {
                TextButton(onClick = { expanded = true }) { Text(selectedTime) }
                DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                    options.forEach { time ->
                        DropdownMenuItem(text = { Text(time) }, onClick = {
                            expanded = false
                            onChange(time)
                        })
                    }
                }
            }
        }
    }
}

@Composable
private fun TextScaleChoice(selectedPercent: Int, onChange: (Int) -> Unit) {
    val options = listOf(85, 100, 115, 130)
    val label = when (selectedPercent) {
        85 -> "Small"
        115 -> "Large"
        130 -> "Extra large"
        else -> "Default"
    }
    var expanded by remember { mutableStateOf(false) }
    Card(shape = RoundedCornerShape(16.dp)) {
        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text("Text size", style = MaterialTheme.typography.titleMedium)
                Text("Adjust app text without changing Android's system font setting.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Box {
                TextButton(onClick = { expanded = true }) { Text(label) }
                DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                    options.forEach { percent ->
                        val optionLabel = when (percent) {
                            85 -> "Small · 85%"
                            100 -> "Default · 100%"
                            115 -> "Large · 115%"
                            else -> "Extra large · 130%"
                        }
                        DropdownMenuItem(text = { Text(optionLabel) }, onClick = {
                            expanded = false
                            onChange(percent)
                        })
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingChoice(
    title: String,
    detail: String,
    selectedMinutes: Int,
    options: List<Int>,
    onChange: (Int) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    Card(shape = RoundedCornerShape(16.dp)) {
        Row(
            Modifier.fillMaxWidth().padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(detail, style = MaterialTheme.typography.bodySmall)
            }
            Box {
                TextButton(onClick = { expanded = true }) {
                    Text("$selectedMinutes min")
                }
                DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                    options.forEach { minutes ->
                        DropdownMenuItem(
                            text = { Text("$minutes minutes") },
                            onClick = {
                                expanded = false
                                onChange(minutes)
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingRow(title: String, detail: String) {
    val motionEnabled = LocalLifelogMotion.current
    Card(
        shape = RoundedCornerShape(23.dp),
        border = androidx.compose.foundation.BorderStroke(
            1.dp,
            MaterialTheme.colorScheme.outline.copy(alpha = 0.16f)
        ),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier.animateContentSize(
            animationSpec = if (motionEnabled) spring(
                dampingRatio = Spring.DampingRatioNoBouncy,
                stiffness = Spring.StiffnessMediumLow
            ) else snap()
        )
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 17.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun ChangeVaultPassphraseDialog(
    busy: Boolean,
    message: String?,
    onDismiss: () -> Unit,
    onSubmit: (CharArray, CharArray) -> Unit
) {
    var current by remember { mutableStateOf("") }
    var replacement by remember { mutableStateOf("") }
    var confirmation by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Change vault passphrase") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Your current passphrase is required. Use at least 12 characters for the new passphrase.")
                OutlinedTextField(current, { current = it }, label = { Text("Current passphrase") }, singleLine = true, visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(), enabled = !busy)
                OutlinedTextField(replacement, { replacement = it }, label = { Text("New passphrase") }, singleLine = true, visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(), enabled = !busy)
                OutlinedTextField(confirmation, { confirmation = it }, label = { Text("Confirm new passphrase") }, singleLine = true, visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(), enabled = !busy)
                if (message != null) Text(message, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = {
            TextButton(
                enabled = !busy && current.isNotEmpty() && replacement.length >= 12 && replacement == confirmation,
                onClick = {
                    val oldChars = current.toCharArray()
                    val newChars = replacement.toCharArray()
                    current = ""; replacement = ""; confirmation = ""
                    onSubmit(oldChars, newChars)
                }
            ) { Text(if (busy) "Changing…" else "Change passphrase") }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !busy) { Text("Cancel") } }
    )
}

@Composable
private fun BackupPassphraseDialog(
    mode: String,
    busy: Boolean,
    message: String?,
    onDismiss: () -> Unit,
    onSubmit: (CharArray) -> Unit
) {
    var passphrase by remember { mutableStateOf("") }
    var confirmation by remember { mutableStateOf("") }
    val exporting = mode == "export"
    val verifying = mode == "verify"
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (exporting) "Create encrypted backup" else if (verifying) "Verify encrypted backup" else "Restore encrypted backup") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(if (exporting) "Choose a backup passphrase (12+ characters). Keep it safe; it is not stored by LIFELOG." else if (verifying) "Enter the backup passphrase. LIFELOG will authenticate and inspect the file without importing or changing any records." else "Enter the passphrase used when this backup was created.")
                OutlinedTextField(passphrase, { passphrase = it }, label = { Text("Backup passphrase") }, singleLine = true, enabled = !busy, visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation())
                if (exporting) OutlinedTextField(confirmation, { confirmation = it }, label = { Text("Confirm passphrase") }, singleLine = true, enabled = !busy, visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation())
                message?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !busy && passphrase.length >= 12 && (!exporting || passphrase == confirmation),
                onClick = {
                    val chars = passphrase.toCharArray()
                    passphrase = ""; confirmation = ""
                    onSubmit(chars)
                }
            ) { Text(if (exporting) "Continue" else "Choose backup file") }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !busy) { Text("Cancel") } }
    )
}
@Composable
private fun MoreNavigationDialog(
    currentFeature: LifelogFeature,
    onFeature: (LifelogFeature) -> Unit,
    onHome: () -> Unit,
    onSettings: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Explore LIFELOG") },
        text = {
            BoxWithConstraints {
                val menuMaxHeight = minOf(520.dp, maxHeight * 0.55f)
                Column(
                    modifier = Modifier.fillMaxWidth()
                        .heightIn(max = menuMaxHeight)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    TextButton(onClick = onHome, modifier = Modifier.fillMaxWidth()) { Text("⌂  Home", modifier = Modifier.fillMaxWidth()) }
                    LifelogFeature.values().forEach { feature ->
                        TextButton(
                            onClick = { onFeature(feature) },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                if (feature == currentFeature) "✓  ${feature.label}" else feature.label,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                    Divider()
                    TextButton(onClick = onSettings, modifier = Modifier.fillMaxWidth()) {
                        Text("⚙  Settings", modifier = Modifier.fillMaxWidth())
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } }
    )
}

@Composable
private fun moodCalendarHeatColor(mood: Mood, entryCount: Int): androidx.compose.ui.graphics.Color {
    val intensity = MoodCalendarModel.intensityLevel(entryCount)
    val alpha = when (intensity) {
        1 -> 0.48f
        2 -> 0.72f
        3 -> 1f
        else -> 0.20f
    }
    return moodCalendarColor(mood).copy(alpha = alpha)
}

private fun moodCalendarColor(mood: Mood): androidx.compose.ui.graphics.Color = when (mood) {
    Mood.GREAT -> androidx.compose.ui.graphics.Color(0xFFD8EEDC)
    Mood.GOOD -> androidx.compose.ui.graphics.Color(0xFFE5F0D9)
    Mood.NEUTRAL -> androidx.compose.ui.graphics.Color(0xFFE8EAE6)
    Mood.LOW -> androidx.compose.ui.graphics.Color(0xFFE5E5F4)
    Mood.DIFFICULT -> androidx.compose.ui.graphics.Color(0xFFF3DDDA)
}


private fun workspaceSymbol(feature: LifelogFeature): String = when (feature) {
    LifelogFeature.TASKS -> "✓"
    LifelogFeature.FINANCES -> "¤"
    LifelogFeature.NOTES -> "✎"
    LifelogFeature.BOOKMARKS -> "↗"
    LifelogFeature.GOALS -> "◎"
    LifelogFeature.MOOD -> "☼"
    LifelogFeature.MEMORIES -> "✧"
    LifelogFeature.DREAMS -> "☾"
    LifelogFeature.TRAVEL -> "⌖"
    LifelogFeature.CAPSULES -> "◷"
    LifelogFeature.TIMELINE -> "⌁"
    LifelogFeature.INSIGHTS -> "▥"
    LifelogFeature.LEGACY -> "◇"
    else -> "✦"
}

@Composable
private fun DashboardScreen(
    entries: List<DiaryEntry>,
    records: List<FeatureRecord>,
    wide: Boolean,
    motionEnabled: Boolean,
    onOpenJournal: () -> Unit,
    onCreateEntry: () -> Unit,
    onOpenFeature: (LifelogFeature) -> Unit
) {
    val today = Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault()).date.toString()
    val todayEntries = entries.count {
        it.createdAt.toLocalDateTime(TimeZone.currentSystemDefault()).date.toString() == today
    }
    val activeGoals = records.count {
        it.feature == LifelogFeature.GOALS &&
            it.status !in setOf("DONE", "COMPLETED", "COMPLETE", "ACHIEVED")
    }
    val recentEntries = entries.sortedByDescending { it.createdAt }.take(3)
    val workspaces = listOf(
        LifelogFeature.TASKS,
        LifelogFeature.FINANCES,
        LifelogFeature.NOTES,
        LifelogFeature.GOALS,
        LifelogFeature.MOOD,
        LifelogFeature.MEMORIES,
        LifelogFeature.DREAMS,
        LifelogFeature.TRAVEL,
        LifelogFeature.CAPSULES,
        LifelogFeature.TIMELINE,
        LifelogFeature.INSIGHTS,
        LifelogFeature.LEGACY
    )
    Column(
        Modifier.fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = if (wide) 34.dp else 20.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(22.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                today,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary
            )
            Text("A little space for you.", style = MaterialTheme.typography.headlineLarge)
            Text(
                "Keep the moments, ideas and progress that matter.",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        WorkspaceHero(
            title = "Make today count",
            subtitle = "Capture a thought, check in with a habit, or revisit a meaningful moment.",
            itemCount = entries.size + records.size,
            primaryActionLabel = "＋  New journal entry",
            onPrimaryAction = onCreateEntry,
            secondaryActionLabel = "Open journal",
            onSecondaryAction = onOpenJournal,
            motionEnabled = motionEnabled
        )

        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            FuturisticSectionHeader("Your overview", "A quiet snapshot of your life so far")
            val overviewStats = listOf(
                Triple("All entries", entries.size.toString(), "Moments you've saved"),
                Triple("Today", todayEntries.toString(), "Entries captured"),
                Triple("Active goals", activeGoals.toString(), "Things in progress")
            )
            overviewStats.chunked(if (wide) 3 else 2).forEach { statRow ->
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    statRow.forEach { (title, value, detail) ->
                        InsightStatCard(title, value, detail, Modifier.weight(1f))
                    }
                    if (statRow.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            FuturisticSectionHeader(
                "Your spaces",
                "Every part of your life, thoughtfully organized"
            )
            workspaces.chunked(if (wide) 3 else 2).forEach { rowFeatures ->
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    rowFeatures.forEach { feature ->
                        FuturisticWorkspaceTile(
                            title = feature.label,
                            subtitle = feature.subtitle,
                            symbol = workspaceSymbol(feature),
                            modifier = Modifier.weight(1f),
                            onClick = { onOpenFeature(feature) },
                            motionEnabled = motionEnabled
                        )
                    }
                    if (rowFeatures.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            FuturisticSectionHeader(
                "Recently written",
                "Pick up where you left off",
                actionLabel = "See journal",
                onAction = onOpenJournal
            )
            if (recentEntries.isEmpty()) {
                WorkspaceEmptyState(
                    "Your story starts here",
                    "Your journal is private and stays on this device unless you choose to export or sync it.",
                    "Write your first entry",
                    onCreateEntry
                )
            } else {
                recentEntries.forEach { entry ->
                    Card(
                        shape = RoundedCornerShape(22.dp),
                        border = androidx.compose.foundation.BorderStroke(
                            1.dp,
                            MaterialTheme.colorScheme.outline.copy(alpha = 0.16f)
                        ),
                        colors = androidx.compose.material3.CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surface
                        ),
                        modifier = Modifier.fillMaxWidth().clickable(onClick = onOpenJournal)
                    ) {
                        Column(
                            Modifier.fillMaxWidth().padding(17.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                entry.createdAt.toLocalDateTime(TimeZone.currentSystemDefault()).date.toString(),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                entry.title.ifBlank { "Untitled entry" },
                                style = MaterialTheme.typography.titleMedium
                            )
                            if (entry.body.isNotBlank()) {
                                Text(
                                    entry.body.take(160),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun AttachmentLibraryDialog(
    items: List<DiaryAttachmentLibraryItem>,
    onDismiss: () -> Unit,
    onPreview: (DiaryAttachmentLibraryItem) -> Unit,
    onDelete: (DiaryAttachmentLibraryItem) -> Unit
) {
    var query by remember { mutableStateOf("") }
    var selectedType by remember { mutableStateOf("ALL") }
    var pendingDelete by remember { mutableStateOf<DiaryAttachmentLibraryItem?>(null) }
    val types = listOf("ALL", "image/", "audio/", "video/", "other")
    val filtered = items.filter { item ->
        val attachment = item.attachment
        val matchesQuery = query.isBlank() || attachment.displayName.contains(query, true) || item.diaryEntryId.contains(query, true)
        val matchesType = when (selectedType) {
            "ALL" -> true
            "other" -> !attachment.mimeType.startsWith("image/") && !attachment.mimeType.startsWith("audio/") && !attachment.mimeType.startsWith("video/")
            else -> attachment.mimeType.startsWith(selectedType)
        }
        matchesQuery && matchesType
    }.sortedBy { it.attachment.displayName.lowercase() }
    if (pendingDelete != null) {
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("Delete attachment?") },
            text = { Text("This permanently removes the encrypted file and its metadata from this device. It cannot be undone.") },
            confirmButton = { TextButton(onClick = { pendingDelete?.let(onDelete); pendingDelete = null }) { Text("Delete") } },
            dismissButton = { TextButton(onClick = { pendingDelete = null }) { Text("Cancel") } }
        )
    } else {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Attachment library") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                Text("${items.size} encrypted file(s) · private app storage", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                OutlinedTextField(value = query, onValueChange = { query = it }, label = { Text("Search files or diary ID") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    types.forEach { type ->
                        FilterChip(selected = selectedType == type, onClick = { selectedType = type }, label = { Text(when (type) { "ALL" -> "All"; "image/" -> "Images"; "audio/" -> "Audio"; "video/" -> "Video"; else -> "Other" }) })
                    }
                }
                if (filtered.isEmpty()) {
                    Text(if (items.isEmpty()) "No attachments have been saved yet." else "No files match this search.", style = MaterialTheme.typography.bodyMedium)
                } else {
                    LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 420.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(filtered, key = { it.attachment.id }) { item ->
                            Card(shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
                                Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(item.attachment.displayName, style = MaterialTheme.typography.titleSmall)
                                    Text("${item.attachment.mimeType} · ${item.attachment.sizeBytes} bytes", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text("Diary record: ${item.diaryEntryId}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        TextButton(onClick = { onPreview(item) }) { Text("Open") }
                                        TextButton(onClick = { pendingDelete = item }, colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)) { Text("Delete") }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } }
    )
    }
}
