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
import androidx.compose.ui.window.DialogProperties
import kotlinx.datetime.Clock

@Composable
fun SyncCenterDialog(
    invitePayload: String?,
    scannedPayload: String?,
    qrMatrix: IntArray?,
    qrSize: Int,
    onCreateInvite: () -> Unit,
    onScanQr: () -> Unit,
    nearbyPeers: List<NearbySyncPeer>,
    lanStatus: String,
    trustedDevices: List<TrustedSyncDevice> = emptyList(),
    onForgetTrustedDevice: (String) -> Unit = {},
    onDiscoverPeers: () -> Unit,
    onStartLanVisibility: () -> Unit,
    onStopLanVisibility: () -> Unit,
    pendingPeerFingerprint: String? = null,
    secureSyncStatus: String = "",
    onStartSecureListener: () -> Unit = {},
    onConnectSecurePeer: (NearbySyncPeer) -> Unit = {},
    onApproveSecureSync: (Boolean) -> Unit = {},
    onRejectSecurePeer: () -> Unit = {},
    onDismiss: () -> Unit
) {
    var manualCode by remember { mutableStateOf("") }
    var message by remember { mutableStateOf<String?>(null) }
    val scanned = remember(scannedPayload) { PairingInviteCodec.parse(scannedPayload, Clock.System.now().toEpochMilliseconds()) }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            modifier = Modifier.fillMaxWidth().widthIn(max = 640.dp).padding(horizontal = 12.dp).heightIn(max = 780.dp),
            shape = RoundedCornerShape(30.dp),
            color = MaterialTheme.colorScheme.surface
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                SyncCenterHero(lanStatus, nearbyPeers.size, trustedDevices.size, onDismiss)
                Text(
                    "Connect another LIFELOG device locally. Pairing codes are generated on this device and are not sent to a LIFELOG server.",
                    style = MaterialTheme.typography.bodyMedium
                )
                HorizontalDivider()
                Text("Same Wi-Fi network", style = MaterialTheme.typography.titleMedium)
                Text("Connect both phones to the same Wi-Fi router or let one phone create a hotspot and join it from the other phone.")
                Text(lanStatus, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = onStartLanVisibility, modifier = Modifier.weight(1f)) { Text("Make visible") }
                    OutlinedButton(onClick = onDiscoverPeers, modifier = Modifier.weight(1f)) { Text("Find devices") }
                }
                OutlinedButton(onClick = onStopLanVisibility, modifier = Modifier.fillMaxWidth()) { Text("Stop visibility") }
                OutlinedButton(
                    onClick = onStartSecureListener,
                    modifier = Modifier.fillMaxWidth(),
                    enabled = invitePayload != null && PairingInviteCodec.parse(invitePayload, Clock.System.now().toEpochMilliseconds()) != null
                ) { Text("Wait for secure pairing request") }
                if (secureSyncStatus.isNotBlank()) {
                    Text(secureSyncStatus, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                }
                if (pendingPeerFingerprint != null) {
                    Card(shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Verify this device", style = MaterialTheme.typography.titleMedium)
                            Text("Compare this SHA-256 identity fingerprint with the other device before approving.")
                            Text(pendingPeerFingerprint, style = MaterialTheme.typography.bodySmall)
                            Button(onClick = { onApproveSecureSync(true) }, modifier = Modifier.fillMaxWidth()) {
                                Text("Approve and send my diary")
                            }
                            OutlinedButton(onClick = { onApproveSecureSync(false) }, modifier = Modifier.fillMaxWidth()) {
                                Text("Approve and receive diary")
                            }
                            TextButton(onClick = onRejectSecurePeer, modifier = Modifier.fillMaxWidth()) { Text("Reject connection") }
                        }
                    }
                }
                if (nearbyPeers.isNotEmpty()) {
                    Text("Devices found on this Wi-Fi", style = MaterialTheme.typography.titleSmall)
                    nearbyPeers.forEach { peer ->
                        Card(shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(12.dp)) {
                                Text(peer.serviceName, style = MaterialTheme.typography.titleSmall)
                                Text(peer.hostAddress + ":" + peer.port, style = MaterialTheme.typography.bodySmall)
                                Text("Discovered only — pairing approval is still required.", style = MaterialTheme.typography.bodySmall)
                                if (scanned != null) {
                                    OutlinedButton(onClick = { onConnectSecurePeer(peer) }, modifier = Modifier.fillMaxWidth()) {
                                        Text("Connect using scanned QR invite")
                                    }
                                }
                            }
                        }
                    }
                }
                HorizontalDivider()
                Text("Trusted devices", style = MaterialTheme.typography.titleMedium)
                Text("Saved on this phone. Presence is detected when the same device ID appears during a local-network scan. This does not prove that its sync receiver is ready.", style = MaterialTheme.typography.bodySmall)
                if (trustedDevices.isEmpty()) {
                    Text("No trusted devices saved yet. A device will appear here only after authenticated pairing and your approval.", style = MaterialTheme.typography.bodySmall)
                } else {
                    trustedDevices.forEach { trusted ->
                        val available = nearbyPeers.any { it.deviceId == trusted.deviceId }
                        Card(shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(trusted.displayName, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                                    Text(if (available) "Seen on Wi-Fi" else "Not seen", color = if (available) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelSmall)
                                }
                                Text("Device ID: " + trusted.deviceId, style = MaterialTheme.typography.bodySmall)
                                Text("Identity: " + trusted.identityFingerprint, style = MaterialTheme.typography.bodySmall)
                                Text("Last seen: " + (trusted.lastSeenEpochMillis?.toString() ?: "Never"), style = MaterialTheme.typography.bodySmall)
                                Text("Last sync: " + (trusted.lastSyncEpochMillis?.toString() ?: "Never"), style = MaterialTheme.typography.bodySmall)
                                Text("Methods: " + trusted.transports.sorted().joinToString(", "), style = MaterialTheme.typography.bodySmall)
                                TextButton(onClick = { onForgetTrustedDevice(trusted.deviceId) }) { Text("Forget device") }
                            }
                        }
                    }
                }
                HorizontalDivider()
                Text("Option 1 · QR code", style = MaterialTheme.typography.titleMedium)
                Text("Like WhatsApp Web: show a QR code here, then scan it from the other LIFELOG device.")
                if (invitePayload != null && PairingInviteCodec.parse(invitePayload, Clock.System.now().toEpochMilliseconds()) != null) {
                    PairingQrCode(qrMatrix, qrSize)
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
                    Text("Pairing code: " + it.token.chunked(4).joinToString(" "))
                    Text("The invite is valid, but the devices are not paired yet. Secure peer approval and transport handshake are still required.")
                }
                HorizontalDivider()
                Text("Option 2 · Pairing code", style = MaterialTheme.typography.titleMedium)
                Text("Enter the 22-character code shown on the other device. This is the same high-entropy secret carried by its QR code.")
                OutlinedTextField(
                    value = manualCode,
                    onValueChange = { manualCode = it.filter { c -> c in 'A'..'Z' || c in 'a'..'z' || c in '0'..'9' || c == '-' || c == '_' }.take(22); message = null },
                    label = { Text("Pairing code") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Button(
                    onClick = {
                        message = if (PairingInviteCodec.isValidToken(manualCode)) {
                            "Code format accepted. The devices are not paired until both approve and complete the secure connection."
                        } else "Enter the complete 22-character code."
                    },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Verify pairing code") }
                message?.let { Text(it, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall) }
                Text(
                    "Security: authenticated Wi-Fi pairing uses installation identity signatures and an encrypted session. Diary transfer starts only after both devices approve the displayed fingerprints and choose opposite transfer directions. Media sync and Windows pairing are not included yet.",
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
private fun PairingQrCode(matrix: IntArray?, matrixSize: Int) {
    if (matrix == null || matrixSize <= 0 || matrix.size != matrixSize * matrixSize) {
        Text("Preparing QR code…")
        return
    }
    Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Canvas(
            modifier = Modifier.size(248.dp).background(Color.White, RoundedCornerShape(12.dp)).padding(8.dp)
        ) {
            val cellW = size.width / matrixSize
            val cellH = size.height / matrixSize
            for (y in 0 until matrixSize) {
                for (x in 0 until matrixSize) {
                    if (matrix[y * matrixSize + x] == 1) {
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

