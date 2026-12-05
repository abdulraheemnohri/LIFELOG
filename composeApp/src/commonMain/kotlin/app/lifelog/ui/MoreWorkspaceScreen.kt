package app.lifelog

import app.lifelog.domain.LifelogFeature
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

private data class MoreWorkspaceDestination(
    val title: String,
    val description: String,
    val action: String,
    val symbol: String,
    val feature: LifelogFeature? = null
)

@Composable
internal fun MoreWorkspaceScreen(
    wide: Boolean,
    onOpenFeature: (LifelogFeature) -> Unit,
    onSyncBackup: () -> Unit,
    onSettings: () -> Unit
) {
    var search by remember { mutableStateOf("") }
    val destinations = listOf(
        MoreWorkspaceDestination("Journal", "Write and revisit your days.", "OPEN JOURNAL", "✎", LifelogFeature.JOURNAL),
        MoreWorkspaceDestination("Tasks & reminders", "Plan work, deadlines and follow-ups.", "OPEN TASKS", "✓", LifelogFeature.TASKS),
        MoreWorkspaceDestination("Income & expenses", "Track money in, money out and budgets.", "OPEN FINANCES", "¤", LifelogFeature.FINANCES),
        MoreWorkspaceDestination("Quick notes", "Capture ideas and useful information.", "OPEN NOTES", "▤", LifelogFeature.NOTES),
        MoreWorkspaceDestination("Bookmarks", "Save links, organize reading notes and revisit useful pages.", "OPEN BOOKMARKS", "↗", LifelogFeature.BOOKMARKS),
        MoreWorkspaceDestination("Goals & habits", "Track routines and progress.", "OPEN GOALS", "◎", LifelogFeature.GOALS),
        MoreWorkspaceDestination("Mood & wellness", "Record how each day felt.", "OPEN WELLNESS", "♡", LifelogFeature.MOOD),
        MoreWorkspaceDestination("Life timeline", "Browse milestones and meaningful moments.", "OPEN TIMELINE", "◷", LifelogFeature.TIMELINE),
        MoreWorkspaceDestination("Memories", "Keep meaningful moments, photos and stories together.", "OPEN MEMORIES", "✧", LifelogFeature.MEMORIES),
        MoreWorkspaceDestination("Dreams", "Capture dreams and notice recurring themes over time.", "OPEN DREAMS", "☾", LifelogFeature.DREAMS),
        MoreWorkspaceDestination("Travel", "Keep trips, places and itineraries in one private space.", "OPEN TRAVEL", "⌖", LifelogFeature.TRAVEL),
        MoreWorkspaceDestination("Time capsules", "Write a note for a future version of yourself.", "OPEN CAPSULES", "◷", LifelogFeature.CAPSULES),
        MoreWorkspaceDestination("Life insights", "Explore local, rule-based patterns from your own records.", "VIEW INSIGHTS", "▥", LifelogFeature.INSIGHTS),
        MoreWorkspaceDestination("Digital legacy", "Prepare private instructions and trusted-recipient details.", "OPEN LEGACY", "◇", LifelogFeature.LEGACY),
        MoreWorkspaceDestination("Sync & backup", "Manage encrypted backups and trusted-device transfers.", "OPEN SYNC & BACKUP", "⇄")
    )
    val filtered = remember(search, destinations) {
        if (search.isBlank()) destinations
        else destinations.filter {
            it.title.contains(search.trim(), ignoreCase = true) ||
                it.description.contains(search.trim(), ignoreCase = true)
        }
    }

    Box(Modifier.fillMaxSize()) {
        androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize()) {
            val columns = when {
                maxWidth >= 1100.dp -> 3
                maxWidth >= 600.dp -> 2
                else -> 1
            }
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = if (wide) 32.dp else 18.dp, vertical = 22.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        "LIFELOG  ·  PRIVATE SPACE",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text("Your spaces.", style = MaterialTheme.typography.headlineLarge)
                    Text(
                        "Every part of your life, thoughtfully organized in one private workspace.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                OutlinedTextField(
                    value = search,
                    onValueChange = { search = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    shape = RoundedCornerShape(18.dp),
                    label = { Text("Search workspaces") },
                    leadingIcon = { Text("⌕", style = MaterialTheme.typography.titleLarge) },
                    trailingIcon = {
                        if (search.isNotEmpty()) TextButton(onClick = { search = "" }) { Text("Clear") }
                    }
                )

                if (filtered.isEmpty()) {
                    Text(
                        "No workspaces match “$search”. Try another search.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                filtered.chunked(columns).forEach { rowDestinations ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        rowDestinations.forEach { destination ->
                            Card(
                                modifier = Modifier
                                    .weight(1f)
                                    .clickable {
                                        val feature = destination.feature
                                        if (feature == null) onSyncBackup() else onOpenFeature(feature)
                                    },
                                shape = RoundedCornerShape(22.dp),
                                border = BorderStroke(
                                    1.dp,
                                    MaterialTheme.colorScheme.outline.copy(alpha = 0.22f)
                                ),
                                colors = CardDefaults.cardColors(
                                    containerColor = MaterialTheme.colorScheme.surface
                                )
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 17.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Box(
                                        modifier = Modifier.padding(bottom = 2.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            destination.symbol,
                                            style = MaterialTheme.typography.titleLarge,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                    Text(destination.title, style = MaterialTheme.typography.titleMedium)
                                    Text(
                                        destination.description,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Text(
                                        destination.action + "  →",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        }
                        repeat(columns - rowDestinations.size) { Spacer(Modifier.weight(1f)) }
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("●", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                    Text(
                        "PRIVATE  ·  STORED LOCALLY",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = onSettings) { Text("Settings") }
                }
            }
        }
    }
}
