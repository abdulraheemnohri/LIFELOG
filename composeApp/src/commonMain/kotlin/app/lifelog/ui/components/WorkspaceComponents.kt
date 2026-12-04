package app.lifelog.ui.components

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/** Premium adaptive hero with a restrained animated accent, not a distracting always-on shimmer. */
@Composable
fun WorkspaceHero(
    title: String,
    subtitle: String,
    itemCount: Int,
    primaryActionLabel: String,
    onPrimaryAction: () -> Unit,
    secondaryActionLabel: String? = null,
    onSecondaryAction: (() -> Unit)? = null,
    motionEnabled: Boolean = true
) {
    val glow by animateFloatAsState(
        targetValue = if (motionEnabled) 0.26f else 0.12f,
        animationSpec = if (motionEnabled) tween(650) else snap(),
        label = "lifelog-hero-glow-alpha"
    )
    val shape = RoundedCornerShape(28.dp)
    val colors = MaterialTheme.colorScheme
    Card(
        shape = shape,
        border = BorderStroke(1.dp, colors.primary.copy(alpha = 0.20f)),
        colors = CardDefaults.cardColors(containerColor = colors.primaryContainer),
        modifier = Modifier.fillMaxWidth().animateContentSize(spring())
    ) {
        Box(
            Modifier
                .background(
                    Brush.linearGradient(
                        listOf(
                            colors.primaryContainer,
                            colors.tertiaryContainer.copy(alpha = 0.88f),
                            colors.primaryContainer
                        )
                    )
                )
                .border(1.dp, colors.primary.copy(alpha = glow), shape)
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(22.dp),
                verticalArrangement = Arrangement.spacedBy(11.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(Modifier.background(colors.primary.copy(alpha = 0.12f), RoundedCornerShape(50)).padding(horizontal = 11.dp, vertical = 6.dp)) {
                        Text("✦  YOUR PRIVATE SPACE", style = MaterialTheme.typography.labelSmall, color = colors.primary)
                    }
                    Spacer(Modifier.weight(1f))
                    Text("●  ON DEVICE", style = MaterialTheme.typography.labelSmall, color = colors.primary)
                }
                Text(title, style = MaterialTheme.typography.headlineSmall, color = colors.onPrimaryContainer)
                Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = colors.onPrimaryContainer.copy(alpha = 0.82f))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "$itemCount saved " + if (itemCount == 1) "item" else "items",
                        style = MaterialTheme.typography.labelLarge,
                        color = colors.primary
                    )
                    Spacer(Modifier.weight(1f))
                    Text("LOCAL FIRST  ·  PRIVATE", style = MaterialTheme.typography.labelSmall, color = colors.onPrimaryContainer.copy(alpha = 0.68f))
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Button(onClick = onPrimaryAction, modifier = Modifier.weight(1f)) {
                        Text(primaryActionLabel)
                    }
                    if (secondaryActionLabel != null && onSecondaryAction != null) {
                        OutlinedButton(onClick = onSecondaryAction, modifier = Modifier.weight(1f)) {
                            Text(secondaryActionLabel)
                        }
                    }
                }
            }
        }
    }
}

/** Section title with a compact supporting label for dashboard hierarchy. */
@Composable
fun FuturisticSectionHeader(
    title: String,
    supportingText: String? = null,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null
) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            if (supportingText != null) {
                Text(supportingText, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (actionLabel != null && onAction != null) {
            OutlinedButton(onClick = onAction) { Text(actionLabel) }
        }
    }
}

/** Press-responsive workspace tile with a subtle scale spring and accessible Material card semantics. */
@Composable
fun FuturisticWorkspaceTile(
    title: String,
    subtitle: String,
    symbol: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    motionEnabled: Boolean = true
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (pressed && motionEnabled) 0.975f else 1f,
        animationSpec = if (motionEnabled) spring() else snap(),
        label = "workspace-tile-press"
    )
    val shape = RoundedCornerShape(22.dp)
    Card(
        shape = shape,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.22f)),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = modifier
            .scale(pressScale)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .animateContentSize()
    ) {
        Column(
            Modifier.fillMaxWidth().padding(15.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                Modifier
                    .background(MaterialTheme.colorScheme.primaryContainer, RoundedCornerShape(15.dp))
                    .padding(horizontal = 11.dp, vertical = 8.dp)
            ) {
                Text(symbol, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
            }
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Empty and no-search-results states share the same visual hierarchy. */
@Composable
fun WorkspaceEmptyState(
    title: String,
    detail: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null
) {
    Card(shape = RoundedCornerShape(22.dp), modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text("✧", style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.primary)
            Text(title, style = MaterialTheme.typography.titleLarge)
            Text(detail, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (actionLabel != null && onAction != null) {
                Spacer(Modifier.height(2.dp))
                Button(onClick = onAction) { Text(actionLabel) }
            }
        }
    }
}

/** Consistent stat presentation for dashboard, mood and workspace summaries. */
@Composable
fun InsightStatCard(
    title: String,
    value: String,
    detail: String,
    modifier: Modifier = Modifier
) {
    Card(
        shape = RoundedCornerShape(22.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.18f)),
        modifier = modifier.fillMaxWidth().animateContentSize(spring())
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(17.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text(value, style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.primary)
        }
    }
}
