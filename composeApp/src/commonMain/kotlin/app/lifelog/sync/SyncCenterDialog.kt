package app.lifelog.sync

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import kotlinx.datetime.Clock

private const val PAIRING_PREFIX = "LIFELOG-PAIR:1:"

@Composable
fun SyncCenterDialog(
    invitePayload: String?,
    scannedPayload: String?,
    onCreateInvite: () -> Unit,
    onScanQr: () -> Unit,
    onDismiss: () -> Unit
) {
    var manualCode by remember { mutableStateOf("") }
    var message by remember { mutableStateOf<String?>(null) }
    val scanned = remember(scannedPayload) { validateInvite(scannedPayload) }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(26.dp),
            color = MaterialTheme.colorScheme.surface
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().heightIn(max = 680.dp)
                    .verticalScroll(rememberScrollState()).padding(22.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Text("Device pairing", style = MaterialTheme.typography.headlineSmall)
                Text(
                    "Connect another LIFELOG device locally. Pairing codes are generated on this device and are not sent to a LIFELOG server.",
                    style = MaterialTheme.typography.bodyMedium
                )
                HorizontalDivider()
                Text("Option 1 · QR code", style = MaterialTheme.typography.titleMedium)
                Text("Like WhatsApp Web: show a QR code here, then scan it from the other LIFELOG device.")
                if (invitePayload != null && validateInvite(invitePayload) != null) {
                    PairingQrCode(invitePayload)
                    val token = invitePayload.substringAfterLast(':')
                    Text("Manual pairing code", style = MaterialTheme.typography.titleSmall)
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            token.chunked(4).joinToString(" "),
                            modifier = Modifier.padding(14.dp),
                            style = MaterialTheme.typography.titleLarge
                        )
                    }
                    Text("This invite expires after five minutes. Keep the code private.")
                } else {
                    OutlinedButton(onClick = onCreateInvite, modifier = Modifier.fillMaxWidth()) {
                        Text("Generate QR pairing code")
                    }
                }
                OutlinedButton(onClick = onScanQr, modifier = Modifier.fillMaxWidth()) {
                    Text("Scan QR code from other device")
                }
                scanned?.let {
                    Text("QR scanned and format verified", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleSmall)
                    Text("Pairing code: " + it.chunked(4).joinToString(" "))
                    Text("The invite is valid, but the devices are not paired yet. Secure peer approval and transport handshake are the next sync milestone.")
                }
                HorizontalDivider()
                Text("Option 2 · Pairing code", style = MaterialTheme.typography.titleMedium)
                Text("Enter the 22-character code shown on the other device. This is the same high-entropy secret carried by its QR code.")
                OutlinedTextField(
                    value = manualCode,
                    onValueChange = { manualCode = it.filter { c -> c.isLetterOrDigit() || c == '-' || c == '_' }.take(22); message = null },
                    label = { Text("Pairing code") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Button(
                    onClick = {
                        message = if (manualCode.length == 22 && manualCode.all { it.isLetterOrDigit() || it == '-' || it == '_' }) {
                            "Code format accepted. The devices are not paired until both approve and complete the secure connection."
                        } else "Enter the complete 22-character code."
                    },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Verify pairing code") }
                message?.let { Text(it, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall) }
                Text(
                    "Security status: pairing UI only. No device is marked paired and no diary data is transferred by this screen yet.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDismiss) { Text("Close") }
                }
            }
        }
    }
}

@Composable
private fun PairingQrCode(payload: String) {
    val matrix = remember(payload) {
        runCatching {
            com.google.zxing.qrcode.QRCodeWriter().encode(
                payload,
                com.google.zxing.BarcodeFormat.QR_CODE,
                480,
                480,
                mapOf(com.google.zxing.EncodeHintType.MARGIN to 2)
            )
        }.getOrNull()
    }
    if (matrix == null) {
        Text("Could not generate QR code.", color = MaterialTheme.colorScheme.error)
        return
    }
    Box(
        modifier = Modifier.fillMaxWidth(),
        contentAlignment = Alignment.Center
    ) {
        Canvas(
            modifier = Modifier.size(248.dp).background(Color.White, RoundedCornerShape(12.dp)).padding(8.dp)
        ) {
            val cellW = size.width / matrix.width
            val cellH = size.height / matrix.height
            for (y in 0 until matrix.height) {
                for (x in 0 until matrix.width) {
                    if (matrix[x, y]) {
                        drawRect(
                            color = Color.Black,
                            topLeft = Offset(x * cellW, y * cellH),
                            size = Size(cellW + 0.25f, cellH + 0.25f)
                        )
                    }
                }
            }
        }
    }
}

private fun validateInvite(payload: String?): String? {
    if (payload == null || !payload.startsWith(PAIRING_PREFIX)) return null
    val fields = payload.removePrefix(PAIRING_PREFIX).split(':')
    if (fields.size != 2) return null
    val expiry = fields[0].toLongOrNull() ?: return null
    val token = fields[1]
    if (expiry <= Clock.System.now().toEpochMilliseconds()) return null
    if (token.length != 22 || token.any { !(it.isLetterOrDigit() || it == '-' || it == '_') }) return null
    return token
}
