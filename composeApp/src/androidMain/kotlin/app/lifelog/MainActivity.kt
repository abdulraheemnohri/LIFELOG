package app.lifelog

import android.os.Bundle
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import app.lifelog.sync.AndroidLanDiscovery
import app.lifelog.sync.NearbySyncPeer
import app.lifelog.sync.AndroidTrustedDeviceStore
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
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

class MainActivity : ComponentActivity() {
    private var interactionSignal by mutableIntStateOf(0)
    private var backgroundLockSignal by mutableIntStateOf(0)
    private var pairingInvitePayload by mutableStateOf<String?>(null)
    private var scannedPairingPayload by mutableStateOf<String?>(null)
    private var pairingQrMatrix by mutableStateOf<IntArray?>(null)
    private var pairingQrSize by mutableIntStateOf(0)
    private var nearbyPeers by mutableStateOf<List<NearbySyncPeer>>(emptyList())
    private var trustedDevices by mutableStateOf<List<TrustedSyncDevice>>(emptyList())
    private val localDeviceId: String by lazy {
        val prefs = getSharedPreferences("lifelog_device_identity", MODE_PRIVATE)
        prefs.getString("device_id", null) ?: UUID.randomUUID().toString().replace("-", "").also {
            check(prefs.edit().putString("device_id", it).commit()) { "Could not save this device identity." }
        }
    }
    private val trustedStore by lazy { AndroidTrustedDeviceStore(this) }
    private var lanStatus by mutableStateOf("Not visible on local Wi-Fi")
    private var lanRegistration: AutoCloseable? = null
    private val lanDiscovery by lazy { AndroidLanDiscovery(this) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        trustedDevices = runCatching { trustedStore.list() }.getOrDefault(emptyList())
        setContent {
            LifelogApp(
                platformContext = this@MainActivity,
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
                onStopLanVisibility = { stopLanVisibility() }
            )
        }
    }

    private fun startLanVisibility() {
        runCatching {
            lanRegistration?.close()
            lanRegistration = lanDiscovery.advertise(38471, localDeviceId) { status -> runOnUiThread { lanStatus = status } }
            lanStatus = "Starting local Wi-Fi visibility…"
        }.onFailure { lanStatus = it.message ?: "Could not advertise on local Wi-Fi." }
    }

    private fun stopLanVisibility() {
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
    override fun onUserInteraction() {
        super.onUserInteraction()
        interactionSignal++
    }

    /** Lock before the Activity becomes hidden, including app switching and screen lock. */
    override fun onStop() {
        stopLanVisibility()
        backgroundLockSignal++
        super.onStop()
    }
}
