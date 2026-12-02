package app.lifelog.sync

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.EOFException
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.UUID

/**
 * Android transport primitives for encrypted LIFELOG sync frames.
 *
 * This class deliberately transports opaque bytes only. Callers MUST encrypt and authenticate
 * the complete sync bundle before passing it here. It does not serialize diary records or
 * decide conflict resolution.
 */
class AndroidLocalSyncTransport(context: Context) {
    private val appContext = context.applicationContext

    suspend fun sendOverWifiHotspot(
        hostAddress: String,
        port: Int = DEFAULT_WIFI_PORT,
        encryptedFrame: ByteArray
    ) = withContext(Dispatchers.IO) {
        validateFrame(encryptedFrame)
        require(hostAddress.isNotBlank()) { "Enter the receiving phone's hotspot IP address." }
        require(port in 1..65535) { "Invalid sync port." }
        Socket().use { socket ->
            socket.connect(InetSocketAddress(hostAddress, port), CONNECT_TIMEOUT_MS)
            writeFrame(socket, encryptedFrame)
        }
    }

    /** Waits for one peer on the current Wi-Fi network or phone hotspot. */
    suspend fun receiveOverWifiHotspot(
        port: Int = DEFAULT_WIFI_PORT,
        onEncryptedFrame: suspend (ByteArray) -> Unit
    ) = withContext(Dispatchers.IO) {
        require(port in 1..65535) { "Invalid sync port." }
        ServerSocket(port).use { server ->
            server.reuseAddress = true
            server.soTimeout = ACCEPT_TIMEOUT_MS
            server.accept().use { socket ->
                socket.soTimeout = READ_TIMEOUT_MS
                onEncryptedFrame(readFrame(socket))
            }
        }
    }

    @SuppressLint("MissingPermission")
    suspend fun sendOverBluetooth(
        pairedDeviceAddress: String,
        encryptedFrame: ByteArray
    ) = withContext(Dispatchers.IO) {
        validateFrame(encryptedFrame)
        requireBluetoothConnectPermission()
        val adapter = bluetoothAdapter()
        val device = adapter.getRemoteDevice(pairedDeviceAddress)
        device.createRfcommSocketToServiceRecord(SERVICE_UUID).use { socket ->
            socket.connect()
            writeFrame(socket, encryptedFrame)
        }
    }

    @SuppressLint("MissingPermission")
    suspend fun receiveOverBluetooth(
        onEncryptedFrame: suspend (ByteArray) -> Unit
    ) = withContext(Dispatchers.IO) {
        requireBluetoothConnectPermission()
        val adapter = bluetoothAdapter()
        adapter.listenUsingRfcommWithServiceRecord(SERVICE_NAME, SERVICE_UUID).use { server ->
            server.accept().use { socket ->
                socket.soTimeout = READ_TIMEOUT_MS
                onEncryptedFrame(readFrame(socket))
            }
        }
    }

    /**
     * USB cable workflow: Android's system document picker writes/reads an encrypted sync
     * archive. Connect the phone to a computer in File Transfer mode and move that archive.
     * This is intentionally file-based; Android apps cannot silently mount arbitrary MTP
     * storage or promise generic USB networking across every handset and Windows driver.
     */
    suspend fun writeUsbTransferArchive(documentUri: Uri, encryptedFrame: ByteArray) =
        withContext(Dispatchers.IO) {
            validateFrame(encryptedFrame)
            val output = appContext.contentResolver.openOutputStream(documentUri, "wt")
                ?: error("Could not open the selected USB transfer document for writing.")
            output.use { stream ->
                DataOutputStream(stream).use { data ->
                    data.write(MAGIC)
                    data.writeInt(encryptedFrame.size)
                    data.write(encryptedFrame)
                    data.flush()
                }
            }
        }

    suspend fun readUsbTransferArchive(documentUri: Uri): ByteArray =
        withContext(Dispatchers.IO) {
            val input = appContext.contentResolver.openInputStream(documentUri)
                ?: error("Could not open the selected LIFELOG sync archive.")
            input.use { stream ->
                DataInputStream(stream).use { data ->
                    val magic = ByteArray(MAGIC.size)
                    data.readFully(magic)
                    require(magic.contentEquals(MAGIC)) { "This is not a LIFELOG sync archive." }
                    val size = data.readInt()
                    require(size in 1..MAX_FRAME_BYTES) { "Sync archive size is invalid." }
                    val frame = ByteArray(size)
                    data.readFully(frame)
                    require(data.read() == -1) { "Unexpected trailing data in sync archive." }
                    frame
                }
            }
        }

    private fun bluetoothAdapter(): BluetoothAdapter {
        val manager = appContext.getSystemService(BluetoothManager::class.java)
        return manager?.adapter ?: error("This Android device does not support Bluetooth.")
    }

    private fun requireBluetoothConnectPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            appContext.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED
        ) {
            error("Bluetooth permission is required. Grant Nearby devices access in Android settings.")
        }
    }

    private fun validateFrame(frame: ByteArray) {
        require(frame.isNotEmpty() && frame.size <= MAX_FRAME_BYTES) {
            "Encrypted sync frame must be between 1 byte and 128 MiB."
        }
    }

    private fun writeFrame(socket: Socket, frame: ByteArray) {
        DataOutputStream(socket.getOutputStream()).use { output ->
            output.write(MAGIC)
            output.writeInt(frame.size)
            output.write(frame)
            output.flush()
        }
    }

    private fun readFrame(socket: Socket): ByteArray {
        val input = DataInputStream(socket.getInputStream())
        val magic = ByteArray(MAGIC.size)
        try {
            input.readFully(magic)
        } catch (_: EOFException) {
            throw IllegalStateException("The other device closed the sync connection.")
        }
        require(magic.contentEquals(MAGIC)) { "Peer did not send a LIFELOG sync frame." }
        val size = input.readInt()
        require(size in 1..MAX_FRAME_BYTES) { "Incoming sync frame size is invalid." }
        return ByteArray(size).also { input.readFully(it) }
    }

    private companion object {
        const val SERVICE_NAME = "LIFELOG local sync"
        val SERVICE_UUID: UUID = UUID.fromString("5e54a70d-7e3f-4db5-9a2e-6f4c49464531")
        val MAGIC = byteArrayOf(0x4c, 0x53, 0x59, 0x4e, 0x43, 0x31) // LSYNC1
        const val DEFAULT_WIFI_PORT = 38471
        const val CONNECT_TIMEOUT_MS = 15_000
        const val ACCEPT_TIMEOUT_MS = 120_000
        const val READ_TIMEOUT_MS = 120_000
        const val MAX_FRAME_BYTES = 128 * 1024 * 1024
    }
}
