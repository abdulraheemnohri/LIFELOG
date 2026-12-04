package app.lifelog.sync

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog

private val syncDefaults = mapOf(
    "sync.sameNetworkOnly" to "true",
    "sync.auto.enabled" to "false",
    "sync.auto.onWifi" to "true",
    "sync.auto.onCharging" to "false",
    "sync.auto.onAppOpen" to "false",
    "sync.auto.interval" to "15 minutes",
    "sync.transport.wifi" to "true",
    "sync.transport.bluetooth" to "true",
    "sync.transport.usb" to "true",
    "sync.transport.hotspot" to "true",
    "sync.transport.internetRelay" to "false",
    "sync.content.diary" to "true",
    "sync.content.photos" to "false",
    "sync.content.videos" to "false",
    "sync.content.voice" to "false",
    "sync.content.mood" to "true",
    "sync.content.goals" to "true",
    "sync.content.timeline" to "true",
    "sync.content.capsules" to "true",
    "sync.content.travel" to "true",
    "sync.content.dreams" to "true",
    "sync.content.tasks" to "false",
    "sync.content.finances" to "false",
    "sync.content.notes" to "false",
    "sync.content.settings" to "false",
    "sync.content.attachments" to "false",
    "sync.conflictPolicy" to "Keep both copies",
    "sync.media.onWifiOnly" to "true",
    "sync.confirmBeforeImport" to "true"
)

@Composable
fun SyncOptionsDialog(
    saved: Map<String, String>,
    onSave: (String, String) -> Unit,
    onDismiss: () -> Unit
) {
    val values = remember(saved) { syncDefaults + saved }
    var autoEnabled by remember(values) { mutableStateOf(values["sync.auto.enabled"].toBoolean()) }
    var interval by remember(values) { mutableStateOf(values["sync.auto.interval"] ?: "15 minutes") }
    var conflict by remember(values) { mutableStateOf(values["sync.conflictPolicy"] ?: "Keep both copies") }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface
        ) {
            Column(
                Modifier.fillMaxWidth().heightIn(max = 720.dp)
                    .verticalScroll(rememberScrollState()).padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("Sync options", style = MaterialTheme.typography.headlineSmall)
                Text("Choose network rules, automatic-sync preferences, transfer methods and the data categories included in future sync sessions.", style = MaterialTheme.typography.bodyMedium)
                HorizontalDivider()
                Text("Network & discovery", style = MaterialTheme.typography.titleMedium)
                SyncSwitch("Same Wi-Fi network only", "Only discover and connect to devices on the same local network. Disable to allow hotspot/manual network connections.", values, "sync.sameNetworkOnly", onSave)
                SyncSwitch("Wi-Fi network", "Local network TCP transfer.", values, "sync.transport.wifi", onSave)
                SyncSwitch("Phone hotspot", "Use one phone as a hotspot; the other joins it.", values, "sync.transport.hotspot", onSave)
                SyncSwitch("Bluetooth", "Bluetooth Classic transfer for smaller sync batches.", values, "sync.transport.bluetooth", onSave)
                SyncSwitch("USB cable / file hand-off", "Encrypted archive through Android's document picker and MTP.", values, "sync.transport.usb", onSave)
                SyncSwitch("Internet relay (optional)", "Disabled by default. Would require a user-operated/self-hosted relay; no LIFELOG cloud is provided.", values, "sync.transport.internetRelay", onSave)
                HorizontalDivider()
                Text("Automatic sync", style = MaterialTheme.typography.titleMedium)
                SwitchRow("Enable automatic sync", "Preference only until paired-device handshake and scheduler are completed.", autoEnabled, {
                    autoEnabled = it
                    onSave("sync.auto.enabled", it.toString())
                })
                OptionRow("Sync interval", interval, listOf("When app opens", "5 minutes", "15 minutes", "30 minutes", "1 hour", "6 hours", "Daily")) {
                    interval = it
                    onSave("sync.auto.interval", it)
                }
                SyncSwitch("When connected to Wi-Fi", "Do not use mobile data for background sync.", values, "sync.auto.onWifi", onSave)
                SyncSwitch("Only while charging", "Reduce battery usage during large transfers.", values, "sync.auto.onCharging", onSave)
                SyncSwitch("Check when app opens", "A future scheduler can check for changes on launch.", values, "sync.auto.onAppOpen", onSave)
                HorizontalDivider()
                Text("Select what to sync", style = MaterialTheme.typography.titleMedium)
                Text("Turn off any category you want to keep only on this device.", style = MaterialTheme.typography.bodySmall)
                SyncSwitch("Diary entries", "Titles, text, dates and favorites.", values, "sync.content.diary", onSave)
                SyncSwitch("Photos", "Photo attachments; large transfer.", values, "sync.content.photos", onSave)
                SyncSwitch("Videos", "Video attachments; large transfer.", values, "sync.content.videos", onSave)
                SyncSwitch("Voice diaries", "Audio recordings and voice notes.", values, "sync.content.voice", onSave)
                SyncSwitch("Mood records", "Mood journal entries.", values, "sync.content.mood", onSave)
                SyncSwitch("Goals & habits", "Goals, habit records and progress.", values, "sync.content.goals", onSave)
                SyncSwitch("Timeline", "Timeline/workspace records.", values, "sync.content.timeline", onSave)
                SyncSwitch("Time capsules", "Locked/unlock-date capsule records.", values, "sync.content.capsules", onSave)
                SyncSwitch("Travel diary", "Travel records and notes.", values, "sync.content.travel", onSave)
                SyncSwitch("Dream journal", "Dream records and notes.", values, "sync.content.dreams", onSave)
                SyncSwitch("Tasks & reminders", "Task titles, due dates, priority and progress. Opt-in because reminders are device-local.", values, "sync.content.tasks", onSave)
                SyncSwitch("Income & expenses", "Financial transaction records and amounts. Opt-in for privacy.", values, "sync.content.finances", onSave)
                SyncSwitch("Quick notes", "Private notes, tags and categories.", values, "sync.content.notes", onSave)
                SyncSwitch("App settings", "Appearance and non-secret preferences.", values, "sync.content.settings", onSave)
                SyncSwitch("Other attachments", "Additional files and related metadata.", values, "sync.content.attachments", onSave)
                HorizontalDivider()
                Text("Safety & conflict handling", style = MaterialTheme.typography.titleMedium)
                OptionRow("When the same record differs", conflict, listOf("Keep both copies", "Ask me each time", "Keep newest after review")) {
                    conflict = it
                    onSave("sync.conflictPolicy", it)
                }
                SyncSwitch("Confirm before importing", "Show a preview and require confirmation before adding incoming records.", values, "sync.confirmBeforeImport", onSave)
                SyncSwitch("Transfer media on Wi-Fi only", "Avoid sending large media files over Bluetooth or mobile data.", values, "sync.media.onWifiOnly", onSave)
                Text("Manual authenticated Wi-Fi sync transfers the selected diary/workspace categories and enabled attachment types when both devices approve the session. Attachments require the vault to be unlocked on both devices. Automatic background sync, Bluetooth transport and USB cable transfer are not active yet.", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDismiss) { Text("Done") }
                }
            }
        }
    }
}

@Composable
private fun SyncSwitch(
    title: String,
    detail: String,
    values: Map<String, String>,
    key: String,
    onSave: (String, String) -> Unit
) {
    SwitchRow(title, detail, (values[key] ?: syncDefaults[key] ?: "false").toBoolean()) {
        onSave(key, it.toString())
    }
}

@Composable
private fun SwitchRow(title: String, detail: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Card(shape = RoundedCornerShape(14.dp)) {
        Row(Modifier.fillMaxWidth().padding(14.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                Text(detail, style = MaterialTheme.typography.bodySmall)
            }
            Switch(checked = checked, onCheckedChange = onChange)
        }
    }
}

@Composable
private fun OptionRow(
    title: String,
    selected: String,
    options: List<String>,
    onSelect: (String) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    Card(shape = RoundedCornerShape(14.dp)) {
        Column(Modifier.fillMaxWidth().padding(14.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Box {
                OutlinedButton(onClick = { expanded = true }, modifier = Modifier.fillMaxWidth()) {
                    Text(selected)
                }
                DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                    options.forEach { option ->
                        DropdownMenuItem(text = { Text(option) }, onClick = {
                            expanded = false
                            onSelect(option)
                        })
                    }
                }
            }
        }
    }
}
