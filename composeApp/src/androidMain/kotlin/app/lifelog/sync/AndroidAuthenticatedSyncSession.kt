package app.lifelog.sync

import java.io.DataInputStream
import java.net.Socket
import java.io.IOException

/**
 * A live TCP channel created only after the pairing handshake and key confirmation succeed.
 *
 * send() accepts plaintext in memory and writes only AES-GCM ciphertext to the socket.
 * receive() returns authenticated plaintext only after frame, sequence and GCM checks pass.
 * The caller owns returned plaintext and must clear it when no longer needed.
 */
class AndroidAuthenticatedSyncSession internal constructor(
    private val socket: Socket,
    val peerDeviceId: String,
    val peerFingerprint: String,
    val transport: String,
    private val codec: AndroidSecureSyncRecordCodec
) : AutoCloseable {
    private val input = DataInputStream(socket.getInputStream())
    private val output = socket.getOutputStream()
    private val sendLock = Any()
    private val receiveLock = Any()
    @Volatile private var closed = false

    /** Encrypts and sends one ordered record. Calls are serialized to preserve sequence order. */
    @Throws(IOException::class)
    fun send(plaintext: ByteArray) = synchronized(sendLock) {
        checkOpen()
        val encrypted = codec.seal(plaintext)
        try {
            val frame = SyncFrameCodec.encode(encrypted)
            try {
                output.write(frame)
                output.flush()
            } finally {
                frame.fill(0)
            }
        } finally {
            encrypted.fill(0)
        }
    }

    /**
     * Reads exactly one bounded frame and authenticates/decrypts its record.
     * Socket read timeout is inherited from the pairing connection.
     */
    @Throws(IOException::class)
    fun receive(): ByteArray = synchronized(receiveLock) {
        checkOpen()
        val header = ByteArray(SyncFrameCodec.HEADER_SIZE)
        input.readFully(header)
        val length = try {
            SyncFrameCodec.payloadLength(header)
        } finally {
            header.fill(0)
        }
        // Encrypted records have a 14-byte record header and a 16-byte GCM tag.
        require(length <= MAX_ENCRYPTED_FRAME_BYTES) { "Encrypted sync frame exceeds the record limit." }
        val encrypted = ByteArray(length)
        input.readFully(encrypted)
        return try {
            codec.open(encrypted)
        } finally {
            encrypted.fill(0)
        }
    }

    /** Persist this peer only after the UI has displayed the fingerprint and approval. */
    fun approveAndTrust(
        store: AndroidTrustedDeviceStore,
        displayName: String,
        userApproved: Boolean,
        nowEpochMillis: Long = System.currentTimeMillis()
    ) {
        require(userApproved) { "The user must approve this device before it is trusted." }
        checkOpen()
        store.trustAfterVerifiedHandshake(
            TrustedSyncDevice(
                deviceId = peerDeviceId,
                displayName = displayName,
                identityFingerprint = peerFingerprint,
                trustedAtEpochMillis = nowEpochMillis,
                lastSeenEpochMillis = nowEpochMillis,
                lastSyncEpochMillis = null,
                transports = setOf(transport)
            ),
            userApproved = true
        )
    }

    fun isConnected(): Boolean = !closed && socket.isConnected && !socket.isClosed

    private fun checkOpen() {
        check(!closed && !socket.isClosed) { "Authenticated sync session is closed." }
    }

    override fun close() {
        if (closed) return
        closed = true
        // Close first so a thread blocked in receive() is released before waiting on its lock.
        runCatching { socket.close() }
        synchronized(sendLock) {
            synchronized(receiveLock) {
                codec.close()
            }
        }
    }

    private companion object {
        const val MAX_ENCRYPTED_FRAME_BYTES = 14 + (8 * 1024 * 1024) + 16
    }
}
