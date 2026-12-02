package app.lifelog

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import app.lifelog.domain.*
import app.lifelog.data.*
import app.lifelog.db.DiaryDatabase
import app.cash.sqldelight.db.SqlDriver
import kotlinx.coroutines.launch
import kotlinx.datetime.Clock

@Composable
fun LifelogApp(platformContext: Any? = null) {
    var selected by remember { mutableStateOf(LifelogFeature.JOURNAL) }
    var dark by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }
    var search by remember { mutableStateOf("") }
    var editing by remember { mutableStateOf<DiaryEntry?>(null) }
    var editorOpen by remember { mutableStateOf(false) }
    val entries = remember { mutableStateListOf<DiaryEntry>() }
    var repository by remember { mutableStateOf<DiaryRepository?>(null) }
    var databaseDriver by remember { mutableStateOf<SqlDriver?>(null) }
    var storageMessage by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(platformContext) {
        try {
            val driver = createDiaryDriver(platformContext)
            databaseDriver = driver
            val repo = SqlDelightDiaryRepository(DiaryDatabase(driver))
            repository = repo
            entries.clear()
            entries.addAll(repo.listEntries())
            storageMessage = null
        } catch (error: Exception) {
            storageMessage = "Local journal could not open: ${error.message ?: "storage error"}"
        }
    }
    DisposableEffect(databaseDriver) {
        onDispose { databaseDriver?.close() }
    }
    var biometric by remember { mutableStateOf(true) }
    var reminders by remember { mutableStateOf(false) }
    var wifiOnly by remember { mutableStateOf(true) }
    var syncEnabled by remember { mutableStateOf(false) }
    var compact by remember { mutableStateOf(false) }
    var analytics by remember { mutableStateOf(false) }
    var settingsMessage by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(repository) {
        val repo = repository ?: return@LaunchedEffect
        try {
            val saved = repo.readSettings()
            dark = saved["appearance.dark"]?.toBooleanStrictOrNull() ?: dark
            biometric = saved["privacy.biometric"]?.toBooleanStrictOrNull() ?: biometric
            reminders = saved["reminders.enabled"]?.toBooleanStrictOrNull() ?: reminders
            wifiOnly = saved["sync.wifiOnly"]?.toBooleanStrictOrNull() ?: wifiOnly
            syncEnabled = saved["sync.enabled"]?.toBooleanStrictOrNull() ?: syncEnabled
            compact = saved["appearance.compact"]?.toBooleanStrictOrNull() ?: compact
            analytics = saved["privacy.analytics"]?.toBooleanStrictOrNull() ?: analytics
        } catch (error: Exception) {
            settingsMessage = "Settings could not be loaded: ${error.message ?: "storage error"}"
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
    val scheme = if (dark) darkColorScheme(primary = androidx.compose.ui.graphics.Color(0xFFB5D2C3), background = androidx.compose.ui.graphics.Color(0xFF111815), surface = androidx.compose.ui.graphics.Color(0xFF1A2420)) else lightColorScheme(primary = androidx.compose.ui.graphics.Color(0xFF58766A), background = androidx.compose.ui.graphics.Color(0xFFF5F4EF), surface = androidx.compose.ui.graphics.Color.White)

    MaterialTheme(colorScheme = scheme) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            BoxWithConstraints {
                val wide = maxWidth >= 760.dp
                Row(Modifier.fillMaxSize()) {
                    if (wide) {
                        NavigationRail(containerColor = MaterialTheme.colorScheme.surface) {
                            Spacer(Modifier.height(12.dp))
                            Text("L", style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(16.dp))
                            NavigationRailItem(selected = !showSettings && selected == LifelogFeature.JOURNAL, onClick = { showSettings = false; selected = LifelogFeature.JOURNAL }, icon = { Text("✎") }, label = { Text("Journal") }, alwaysShowLabel = false)
                            NavigationRailItem(selected = !showSettings && selected == LifelogFeature.MEMORIES, onClick = { showSettings = false; selected = LifelogFeature.MEMORIES }, icon = { Text("▧") }, label = { Text("Memories") }, alwaysShowLabel = false)
                            NavigationRailItem(selected = !showSettings && selected == LifelogFeature.MOOD, onClick = { showSettings = false; selected = LifelogFeature.MOOD }, icon = { Text("♥") }, label = { Text("Mood") }, alwaysShowLabel = false)
                            NavigationRailItem(selected = !showSettings && selected == LifelogFeature.TIMELINE, onClick = { showSettings = false; selected = LifelogFeature.TIMELINE }, icon = { Text("◷") }, label = { Text("Timeline") }, alwaysShowLabel = false)
                            NavigationRailItem(selected = !showSettings && selected == LifelogFeature.INSIGHTS, onClick = { showSettings = false; selected = LifelogFeature.INSIGHTS }, icon = { Text("▥") }, label = { Text("Insights") }, alwaysShowLabel = false)
                            Spacer(Modifier.weight(1f))
                            NavigationRailItem(selected = showSettings, onClick = { showSettings = true }, icon = { Text("⚙") }, label = { Text("Settings") }, alwaysShowLabel = false)
                        }
                    }
                    Column(Modifier.weight(1f).fillMaxHeight()) {
                        Row(Modifier.fillMaxWidth().padding(horizontal = if (wide) 32.dp else 20.dp, vertical = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(if (showSettings) "YOUR PREFERENCES" else "YOUR PRIVATE SPACE", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                Text(if (showSettings) "Settings" else "LIFELOG", style = MaterialTheme.typography.headlineMedium)
                            }
                            TextButton(onClick = { dark = !dark; persistSetting("appearance.dark", dark) }) { Text(if (dark) "☀ Light" else "☾ Dark") }
                            if (!wide) TextButton(onClick = { showSettings = !showSettings }) { Text(if (showSettings) "Close" else "⚙") }
                        }
                        if (showSettings) SettingsScreen(
                            biometric, { biometric = it; persistSetting("privacy.biometric", it) }, reminders, { reminders = it; persistSetting("reminders.enabled", it) },
                            wifiOnly, { wifiOnly = it; persistSetting("sync.wifiOnly", it) }, syncEnabled, { syncEnabled = it; persistSetting("sync.enabled", it) },
                            compact, { compact = it; persistSetting("appearance.compact", it) }, analytics, { analytics = it; persistSetting("privacy.analytics", it) },
                            settingsMessage
                        ) else when (selected) {
                            LifelogFeature.JOURNAL -> JournalScreen(entries, search, { search = it }, { editing = null; editorOpen = true }, { entry -> editing = entry; editorOpen = true }, { id -> scope.launch { try { val repo = repository ?: error("Local database is not ready"); repo.deleteEntry(id); entries.removeAll { it.id == id }; storageMessage = null } catch (error: Exception) { storageMessage = "Delete failed: ${error.message ?: "storage error"}" } } }, { id -> scope.launch { try { val repo = repository ?: error("Local database is not ready"); val index = entries.indexOfFirst { it.id == id }; if (index >= 0) { val updated = entries[index].copy(isFavorite = !entries[index].isFavorite); repo.saveEntry(updated); entries[index] = updated }; storageMessage = null } catch (error: Exception) { storageMessage = "Favorite update failed: ${error.message ?: "storage error"}" } } }, wide, compact, storageMessage)
                            LifelogFeature.INSIGHTS -> InsightsScreen(entries.toList())
                            else -> FeatureScreen(selected, entries.size, { selected = LifelogFeature.JOURNAL }, { editing = null; editorOpen = true })
                        }
                        if (!wide && !showSettings) NavigationBar {
                            val nav = listOf(LifelogFeature.JOURNAL, LifelogFeature.MEMORIES, LifelogFeature.MOOD, LifelogFeature.TIMELINE, LifelogFeature.INSIGHTS)
                            nav.forEach { feature ->
                                NavigationBarItem(selected == feature, { selected = feature }, icon = { Text(feature.label.take(1)) }, label = { Text(feature.label.substringBefore(' ')) })
                            }
                        }
                    }
                }
            }
        }
    }
    if (editorOpen) EntryEditorDialog(
        initial = editing,
        onDismiss = { editorOpen = false; editing = null },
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
                } catch (error: Exception) {
                    storageMessage = "Save failed: ${error.message ?: "storage error"}"
                }
            }
        }
    )
}

@Composable
private fun JournalScreen(
    entries: List<DiaryEntry>, search: String, onSearch: (String) -> Unit, onCreate: () -> Unit,
    onEdit: (DiaryEntry) -> Unit, onDelete: (String) -> Unit, onFavorite: (String) -> Unit,
    wide: Boolean, compact: Boolean, storageMessage: String?
) {
    val filtered = entries.filter { entry ->
        search.isBlank() || entry.title.contains(search, true) || entry.body.contains(search, true) || entry.tags.any { it.contains(search, true) }
    }
    LazyColumn(contentPadding = PaddingValues(horizontal = if (wide) 32.dp else 20.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(if (compact) 8.dp else 14.dp)) {
        item {
            Card(shape = RoundedCornerShape(26.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(24.dp)) {
                    Text("A little space for your life", style = MaterialTheme.typography.headlineSmall)
                    Spacer(Modifier.height(8.dp))
                    Text("Your memories stay yours. Write freely, even offline.")
                    Spacer(Modifier.height(18.dp))
                    Button(onClick = onCreate) { Text("＋ New diary entry") }
                }
            }
        }
        item { OutlinedTextField(value = search, onValueChange = onSearch, modifier = Modifier.fillMaxWidth(), label = { Text("Search entries, tags…") }, singleLine = true, shape = RoundedCornerShape(16.dp)) }
        item { Text("YOUR JOURNAL · ${entries.size} entries", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary) }
        storageMessage?.let { message -> item { Text(message, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) } }
        if (filtered.isEmpty()) item {
            Card(shape = RoundedCornerShape(20.dp), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(20.dp)) {
                    Text(if (search.isBlank()) "Your story starts here" else "No matching entries", style = MaterialTheme.typography.titleLarge)
                    Text(if (search.isBlank()) "Create your first entry and capture a small moment." else "Try another word or tag.")
                    if (search.isBlank()) OutlinedButton(onClick = onCreate) { Text("Write today's entry") }
                }
            }
        }
        items(filtered, key = { it.id }) { entry ->
            Card(shape = RoundedCornerShape(20.dp), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(if (compact) 14.dp else 18.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(entry.title, style = MaterialTheme.typography.titleLarge)
                            Text(entry.createdAt.toString().replace("T", " · ").substringBefore('.'), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.secondary)
                        }
                        TextButton(onClick = { onFavorite(entry.id) }) { Text(if (entry.isFavorite) "★" else "☆") }
                        TextButton(onClick = { onEdit(entry) }) { Text("Edit") }
                        TextButton(onClick = { onDelete(entry.id) }) { Text("Delete") }
                    }
                    if (entry.body.isNotBlank()) Text(entry.body, maxLines = 8, style = MaterialTheme.typography.bodyLarge)
                    entry.mood?.let { Text("Mood: ${it.name.lowercase().replace('_', ' ')}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary) }
                    if (entry.tags.isNotEmpty()) Text(entry.tags.joinToString("  ") { "#$it" }, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary)
                }
            }
        }
        item { Text("LOCAL DATABASE · Stored on this device. Encryption is not yet enabled; avoid sensitive entries.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error) }
    }
}

@Composable
private fun EntryEditorDialog(initial: DiaryEntry?, onDismiss: () -> Unit, onSave: (EntryDraft) -> Unit) {
    var title by remember(initial?.id) { mutableStateOf(initial?.title.orEmpty()) }
    var body by remember(initial?.id) { mutableStateOf(initial?.body.orEmpty()) }
    var tags by remember(initial?.id) { mutableStateOf(initial?.tags?.joinToString(", ").orEmpty()) }
    var mood by remember(initial?.id) { mutableStateOf(initial?.mood) }
    var error by remember { mutableStateOf<String?>(null) }
    Dialog(onDismissRequest = onDismiss) {
        Surface(shape = RoundedCornerShape(26.dp), color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(if (initial == null) "New memory" else "Edit memory", style = MaterialTheme.typography.headlineSmall)
                OutlinedTextField(title, { title = it; error = null }, label = { Text("Title") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                OutlinedTextField(body, { body = it; error = null }, label = { Text("Your memory") }, modifier = Modifier.fillMaxWidth().heightIn(min = 130.dp), minLines = 4)
                OutlinedTextField(tags, { tags = it }, label = { Text("Tags (comma separated)") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                Text("How did it feel?", style = MaterialTheme.typography.titleSmall)
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxWidth()) {
                    Mood.entries.forEach { item ->
                        FilterChip(selected = mood == item, onClick = { mood = if (mood == item) null else item }, label = { Text(item.name.take(3)) })
                    }
                }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDismiss) { Text("Cancel") }
                    Button(onClick = {
                        val draft = EntryDraft(title, body, mood, tags)
                        when (val result = draft.validate()) {
                            DraftValidation.Valid -> onSave(draft)
                            is DraftValidation.Invalid -> error = result.message
                        }
                    }) { Text("Save entry") }
                }
            }
        }
    }
}

@Composable
private fun InsightsScreen(entries: List<DiaryEntry>) {
    val stats = remember(entries) { LifeInsightsCalculator.calculate(entries) }
    LazyColumn(contentPadding = PaddingValues(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { Text("Your life, in numbers", style = MaterialTheme.typography.headlineSmall) }
        item { Text("Calculated on this device. No AI, no account, no network.", style = MaterialTheme.typography.bodyMedium) }
        item { StatCard("Entries", stats.totalEntries.toString(), "Memories written") }
        item { StatCard("Favorites", stats.favoriteEntries.toString(), "Moments marked special") }
        item { StatCard("Days journaled", stats.daysWithEntries.toString(), "Distinct dates with entries") }
        item { Text("Mood distribution", style = MaterialTheme.typography.titleLarge) }
        Mood.entries.forEach { mood -> item { StatCard(mood.name.lowercase().replaceFirstChar { it.uppercase() }, (stats.moodCounts[mood] ?: 0).toString(), "Entries with this mood") } }
        item { Text("Common tags", style = MaterialTheme.typography.titleLarge) }
        if (stats.topTags.isEmpty()) item { Text("Tags will appear here after you add them to entries.") }
        stats.topTags.forEach { (tag, count) -> item { StatCard("#$tag", count.toString(), "Tagged entries") } }
    }
}

@Composable
private fun StatCard(title: String, value: String, detail: String) {
    Card(shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) { Text(title, style = MaterialTheme.typography.titleMedium); Text(detail, style = MaterialTheme.typography.bodySmall) }
            Text(value, style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.primary)
        }
    }
}

@Composable
private fun FeatureScreen(feature: LifelogFeature, entryCount: Int, onJournal: () -> Unit, onCreate: () -> Unit) {
    LazyColumn(contentPadding = PaddingValues(24.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item { Text(feature.label, style = MaterialTheme.typography.headlineLarge) }
        item { Text(feature.subtitle, style = MaterialTheme.typography.bodyLarge) }
        item {
            Card(shape = RoundedCornerShape(22.dp), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(22.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Feature workspace", style = MaterialTheme.typography.titleLarge)
                    Text("This module is being built on top of the local diary foundation. The current prototype has $entryCount journal entries in memory.")
                    Button(onClick = onCreate) { Text("＋ Capture a memory") }
                    OutlinedButton(onClick = onJournal) { Text("Open journal") }
                }
            }
        }
        item { Text("This screen is a module entry point. Dedicated workflows, storage and security tests are still required.", style = MaterialTheme.typography.bodySmall) }
    }
}

@Composable
private fun SettingsScreen(
    biometric: Boolean, setBiometric: (Boolean) -> Unit,
    reminders: Boolean, setReminders: (Boolean) -> Unit,
    wifiOnly: Boolean, setWifiOnly: (Boolean) -> Unit,
    syncEnabled: Boolean, setSyncEnabled: (Boolean) -> Unit,
    compact: Boolean, setCompact: (Boolean) -> Unit,
    analytics: Boolean, setAnalytics: (Boolean) -> Unit,
    settingsMessage: String?
) {
    LazyColumn(contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        settingsMessage?.let { message -> item { Text(message, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) } }
        item { Text("Privacy & security", style = MaterialTheme.typography.titleLarge) }
        item { SettingToggle("Biometric unlock", "UI preference only; secure key release is not wired", biometric, setBiometric) }
        item { SettingRow("Automatic lock", "Policy model: 1 minute • platform lock integration pending") }
        item { SettingRow("Encrypted vault", "AES-GCM key lifecycle is not yet connected") }
        item { SettingRow("Recovery key", "Recovery workflow is not yet implemented") }
        item { Text("Sync", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(top = 10.dp)) }
        item { SettingToggle("Automatic sync", "Off until secure pairing and encrypted transport are ready", syncEnabled, setSyncEnabled) }
        item { SettingToggle("Wi-Fi only", "Preferred sync network", wifiOnly, setWifiOnly) }
        item { SettingRow("Device pairing", "No devices paired") }
        item { Text("Experience", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(top = 10.dp)) }
        item { SettingToggle("Daily reminder", "Reminder scheduling is not yet connected", reminders, setReminders) }
        item { SettingToggle("Compact layout", "Reduce spacing in the journal", compact, setCompact) }
        item { SettingRow("Appearance", "Use the Light / Dark control in the header") }
        item { SettingRow("Language", "System language • localization pending") }
        item { SettingRow("Export & backup", "Encrypted archive workflow pending") }
        item { SettingRow("Digital legacy", "Trusted recipient workflow pending") }
        item { SettingToggle("Anonymous analytics", "Disabled by default; no analytics SDK is included", analytics, setAnalytics) }
        item { Text("LIFELOG prototype · no advertising SDK · no mandatory subscription · no AI processing.", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(vertical = 12.dp)) }
    }
}

@Composable
private fun SettingToggle(title: String, detail: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Card(shape = RoundedCornerShape(16.dp)) {
        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) { Text(title, style = MaterialTheme.typography.titleMedium); Text(detail, style = MaterialTheme.typography.bodySmall) }
            Switch(checked = checked, onCheckedChange = onChange)
        }
    }
}

@Composable
private fun SettingRow(title: String, detail: String) {
    Card(shape = RoundedCornerShape(16.dp)) {
        Column(Modifier.fillMaxWidth().padding(16.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(detail, style = MaterialTheme.typography.bodySmall)
        }
    }
}
