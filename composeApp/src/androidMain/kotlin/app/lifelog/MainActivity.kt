package app.lifelog

import android.os.Bundle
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

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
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
                onScanPairingQr = { scanPairingQr() }
            )
        }
    }

    private fun createPairingInvite() {
        val random = ByteArray(16)
        SecureRandom().nextBytes(random)
        val token = Base64.encodeToString(random, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
        random.fill(0)
        val expiresAt = System.currentTimeMillis() + 5 * 60 * 1000L
        val payload = "LIFELOG-PAIR:1:$expiresAt:$token"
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

    /** Refresh vault inactivity deadline for foreground user input. */
    override fun onUserInteraction() {
        super.onUserInteraction()
        interactionSignal++
    }

    /** Lock before the Activity becomes hidden, including app switching and screen lock. */
    override fun onStop() {
        backgroundLockSignal++
        super.onStop()
    }
}
