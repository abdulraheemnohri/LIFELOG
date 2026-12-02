package app.lifelog

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.lifelog.domain.LifelogFeature
import app.lifelog.domain.ThemeMode

private val Ink = androidx.compose.ui.graphics.Color(0xFF18221F)
private val Sage = androidx.compose.ui.graphics.Color(0xFF58766A)
private val Canvas = androidx.compose.ui.graphics.Color(0xFFF5F4EF)

@Composable
fun LifelogApp() {
    var selected by remember { mutableStateOf(LifelogFeature.JOURNAL) }
    var dark by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }
    val scheme = if (dark) darkColorScheme(primary = androidx.compose.ui.graphics.Color(0xFFB5D2C3), background = androidx.compose.ui.graphics.Color(0xFF111815), surface = androidx.compose.ui.graphics.Color(0xFF1A2420)) else lightColorScheme(primary = Sage, background = Canvas, surface = androidx.compose.ui.graphics.Color.White)
    MaterialTheme(colorScheme = scheme) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            BoxWithConstraints {
                val wide = maxWidth >= 760.dp
                Row(Modifier.fillMaxSize()) {
                    if (wide && !showSettings) NavigationRail(containerColor = MaterialTheme.colorScheme.surface) {
                        Spacer(Modifier.height(18.dp))
                        Text("L", style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(18.dp))
                        LifelogFeature.entries.forEach { feature ->
                            NavigationRailItem(selected == feature, onClick = { selected = feature }, icon = { Text(feature.label.take(1)) }, label = { Text(feature.label) }, alwaysShowLabel = false)
                        }
                        Spacer(Modifier.weight(1f))
                        NavigationRailItem(showSettings, { showSettings = true }, icon = { Text("⚙") }, label = { Text("Settings") })
                    }
                    Column(Modifier.weight(1f).fillMaxHeight()) {
                        Row(Modifier.fillMaxWidth().padding(horizontal = if (wide) 32.dp else 20.dp, vertical = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(if (showSettings) "PREFERENCES" else "YOUR PRIVATE SPACE", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                Text(if (showSettings) "Settings" else "LIFELOG", style = MaterialTheme.typography.headlineMedium)
                            }
                            TextButton(onClick = { dark = !dark }) { Text(if (dark) "☀ Light" else "☾ Dark") }
                            if (!wide) TextButton(onClick = { showSettings = !showSettings }) { Text(if (showSettings) "Close" else "⚙") }
                        }
                        if (showSettings) SettingsScreen()
                        else DashboardScreen(selected, wide)
                        if (!wide) NavigationBar {
                            listOf(LifelogFeature.JOURNAL, LifelogFeature.MEMORIES, LifelogFeature.MOOD, LifelogFeature.TIMELINE, LifelogFeature.GOALS).forEach { feature ->
                                NavigationBarItem(selected == feature, { selected = feature }, icon = { Text(feature.label.take(1)) }, label = { Text(feature.label.substringBefore(' ')) })
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DashboardScreen(feature: LifelogFeature, wide: Boolean) {
    LazyColumn(contentPadding = PaddingValues(horizontal = if (wide) 32.dp else 20.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        item {
            Card(shape = RoundedCornerShape(26.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(24.dp)) {
                    Text("A little space for your life", style = MaterialTheme.typography.headlineSmall)
                    Spacer(Modifier.height(8.dp))
                    Text("Your memories stay yours. Write freely, even offline.")
                    Spacer(Modifier.height(18.dp))
                    Button(onClick = { }) { Text("＋ New diary entry") }
                }
            }
        }
        item { Text("YOUR JOURNAL", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary) }
        item {
            Card(shape = RoundedCornerShape(22.dp), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(20.dp)) {
                    Text("Today", style = MaterialTheme.typography.titleLarge)
                    Spacer(Modifier.height(6.dp))
                    Text("No entries yet. Start with one small moment.")
                    Spacer(Modifier.height(14.dp))
                    OutlinedButton(onClick = { }) { Text("Write today's entry") }
                }
            }
        }
        item { Text("EXPLORE", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary) }
        items(LifelogFeature.entries.size) { index ->
            val item = LifelogFeature.entries[index]
            Card(onClick = { }, shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth()) {
                Row(Modifier.padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(item.label.take(1), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleLarge)
                    Spacer(Modifier.width(16.dp))
                    Column(Modifier.weight(1f)) { Text(item.label, style = MaterialTheme.typography.titleMedium); Text(item.subtitle, style = MaterialTheme.typography.bodySmall) }
                    Text("›", style = MaterialTheme.typography.headlineSmall)
                }
            }
        }
    }
}

@Composable
private fun SettingsScreen() {
    var biometric by remember { mutableStateOf(true) }
    var reminders by remember { mutableStateOf(false) }
    var wifiOnly by remember { mutableStateOf(true) }
    var compact by remember { mutableStateOf(false) }
    LazyColumn(contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { Text("Privacy & security", style = MaterialTheme.typography.titleLarge) }
        item { SettingToggle("Biometric unlock", "Use your device's secure authentication", biometric) { biometric = it } }
        item { SettingRow("Automatic lock", "After 1 minute") }
        item { SettingRow("Encrypted vault", "Encryption setup required before production use") }
        item { SettingRow("Recovery key", "Create and verify a recovery key") }
        item { Text("Sync", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(top = 12.dp)) }
        item { SettingRow("Device pairing", "Pair another trusted device") }
        item { SettingToggle("Wi-Fi only", "Restrict background sync to Wi-Fi", wifiOnly) { wifiOnly = it } }
        item { SettingRow("Sync status", "Local-only • no device paired") }
        item { Text("Experience", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(top = 12.dp)) }
        item { SettingToggle("Daily reminder", "Choose a private journaling reminder", reminders) { reminders = it } }
        item { SettingToggle("Compact layout", "Reduce spacing and card height", compact) { compact = it } }
        item { SettingRow("Appearance", "System / Light / Dark") }
        item { SettingRow("Language", "System default") }
        item { SettingRow("Export & backup", "Create an encrypted archive") }
        item { SettingRow("Digital legacy", "Configure trusted recipient and instructions") }
        item { SettingRow("About LIFELOG", "Version 0.1.0 • Apache 2.0") }
        item { Text("No advertising SDKs. No mandatory subscription. No AI processing.", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(vertical = 12.dp)) }
    }
}

@Composable
private fun SettingToggle(title: String, detail: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Card(shape = RoundedCornerShape(16.dp)) {
        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) { Text(title, style = MaterialTheme.typography.titleMedium); Text(detail, style = MaterialTheme.typography.bodySmall) }
            Switch(checked, onChange)
        }
    }
}
@Composable
private fun SettingRow(title: String, detail: String) {
    Card(shape = RoundedCornerShape(16.dp)) {
        Column(Modifier.fillMaxWidth().padding(16.dp)) { Text(title, style = MaterialTheme.typography.titleMedium); Text(detail, style = MaterialTheme.typography.bodySmall) }
    }
}
