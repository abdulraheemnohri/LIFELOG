package app.lifelog.ui.components

import androidx.compose.animation.animateContentSize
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
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.ui.unit.dp

/** Shared LIFELOG visual language: calm surfaces, deliberate hierarchy and restrained accent color. */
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
        targetValue = if (motionEnabled) 0.22f else 0.12f,
        animationSpec = if (motionEnabled) tween(500) else snap(),
        label = "lifelog-hero-accent"
    )
    val shape = RoundedCornerShape(30.dp)
    val colors = MaterialTheme.colorScheme
    Card(
        shape = shape,
        border = BorderStroke(1.dp, colors.primary.copy(alpha = glow)),
        colors = CardDefaults.cardColors(containerColor = colors.primaryContainer),
        modifier = Modifier.fillMaxWidth().animateContentSize(if (motionEnabled) spring() else snap())
    ) {
        Box(
            Modifier.background(
                Brush.linearGradient(
                    listOf(
                        colors.primaryContainer,
                        colors.tertiaryContainer.copy(alpha = 0.72f),
                        colors.primaryContainer
                    )
                )
            )
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 24.dp),
                verticalArrangement = Arrangement.spacedBy(13.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "✦  YOUR PRIVATE SPACE",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.primary
                    )
                    Spacer(Modifier.weight(1f))
                    Text(
                        "●  ON DEVICE",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.primary.copy(alpha = 0.82f)
                    )
                }
                Text(title, style = MaterialTheme.typography.headlineMedium, color = colors.onPrimaryContainer)
                Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = colors.onPrimaryContainer.copy(alpha = 0.82f))
                Text(
                    "$itemCount saved " + if (itemCount == 1) "item" else "items",
                    style = MaterialTheme.typography.labelLarge,
                    color = colors.primary
                )
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    val stackActions = maxWidth < 380.dp
                    if (stackActions) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = onPrimaryAction, modifier = Modifier.fillMaxWidth()) {
                                Text(primaryActionLabel)
                            }
                            if (secondaryActionLabel != null && onSecondaryAction != null) {
                                OutlinedButton(onClick = onSecondaryAction, modifier = Modifier.fillMaxWidth()) {
                                    Text(secondaryActionLabel)
                                }
                            }
                        }
                    } else {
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
    }
}

/** Consistent section heading with optional supporting copy and action. */
@Composable
fun FuturisticSectionHeader(
    title: String,
    supportingText: String? = null,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null
) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(title, style = MaterialTheme.typography.titleLarge)
            if (supportingText != null) {
                Text(supportingText, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (actionLabel != null && onAction != null) {
            OutlinedButton(onClick = onAction) { Text(actionLabel) }
        }
    }
}

/** Tactile workspace tile with a clear icon well and predictable touch target. */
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
    val shape = RoundedCornerShape(24.dp)
    Card(
        shape = shape,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.18f)),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = modifier
            .scale(pressScale)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .animateContentSize(if (motionEnabled) spring() else snap())
    ) {
        Column(
            Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(9.dp)
        ) {
            Box(
                Modifier
                    .background(
                        Brush.linearGradient(listOf(MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.tertiaryContainer, MaterialTheme.colorScheme.primaryContainer)),
                        RoundedCornerShape(17.dp)
                    )
                    .border(BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)), RoundedCornerShape(17.dp))
                    .padding(horizontal = 13.dp, vertical = 10.dp)
            ) {
                Text(symbol, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onPrimaryContainer)
            }
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Shared empty state for first-run and filtered workspace states. */
@Composable
fun WorkspaceEmptyState(
    title: String,
    detail: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null
) {
    Card(
        shape = RoundedCornerShape(26.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.16f)),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                Modifier
                    .background(MaterialTheme.colorScheme.primaryContainer, RoundedCornerShape(18.dp))
                    .padding(13.dp)
            ) {
                Text("✧", style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.primary)
            }
            Text(title, style = MaterialTheme.typography.titleLarge)
            Text(detail, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (actionLabel != null && onAction != null) {
                Spacer(Modifier.height(2.dp))
                Button(onClick = onAction) { Text(actionLabel) }
            }
        }
    }
}

/** Compact metric card used by the dashboard and workspace summaries. */
@Composable
fun InsightStatCard(
    title: String,
    value: String,
    detail: String,
    modifier: Modifier = Modifier
) {
    Card(
        shape = RoundedCornerShape(23.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.16f)),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = modifier.fillMaxWidth().animateContentSize(spring())
    ) {
        Box(
            Modifier.background(
                Brush.linearGradient(
                    listOf(
                        MaterialTheme.colorScheme.surface,
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.20f),
                        MaterialTheme.colorScheme.surface
                    )
                ),
                RoundedCornerShape(23.dp)
            )
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Text(title, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(value, style = MaterialTheme.typography.headlineLarge, color = MaterialTheme.colorScheme.primary)
                Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
