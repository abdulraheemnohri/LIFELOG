package app.lifelog.sync

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.DataInputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket

/**
 * Live Android TCP pairing exchange for the QR/manual one-time invite.
 *
 * This class authenticates a peer and proves both sides derived the same ephemeral session
 * key. It deliberately does NOT mark the peer trusted and does NOT transfer diary data.
 * The caller must display the peer fingerprint and obtain an explicit local user decision.
 */
class AndroidAuthenticatedPairingChannel(context: Context) {
    private val identityStore = AndroidDeviceIdentityStore(context)
    private val replayGuard = AndroidPairingInviteReplayGuard(context)
    @Volatile private var activeListener: ServerSocket? = null
    @Volatile private var activePairingSocket: Socket? = null

    class VerifiedPeer internal constructor(
        val deviceId: String,
        val identityFingerprint: String,
        val transport: String,
        private val secret: ByteArray,
        private val transcriptHash: ByteArray,
        private val isInitiator: Boolean
    ) : AutoCloseable {
        /** Create the ordered AES-GCM record codec bound to this verified handshake. */
        fun createRecordCodec(): AndroidSecureSyncRecordCodec =
            AndroidSecureSyncRecordCodec(secret, transcriptHash, isInitiator)

        /** Persist trust only after the UI has displayed the fingerprint and user approved. */
        fun approveAndTrust(
            store: AndroidTrustedDeviceStore,
            displayName: String,
            userApproved: Boolean,
            nowEpochMillis: Long = System.currentTimeMillis()
        ) {
            require(userApproved) { "The user must approve this device before it is trusted." }
            store.trustAfterVerifiedHandshake(
                TrustedSyncDevice(
                    deviceId = deviceId,
                    displayName = displayName,
                    identityFingerprint = identityFingerprint,
                    trustedAtEpochMillis = nowEpochMillis,
                    lastSeenEpochMillis = nowEpochMillis,
                    lastSyncEpochMillis = null,
                    transports = setOf(transport)
                ),
                userApproved = true
            )
        }

        override fun close() {
            secret.fill(0)
            transcriptHash.fill(0)
        }
    }

    /** Initiator path for same-Wi-Fi and phone-hotspot TCP connections. */
    suspend fun connect(
        hostAddress: String,
        port: Int,
        invite: PairingInvite
    ): VerifiedPeer = withContext(Dispatchers.IO) {
        require(hostAddress.isNotBlank()) { "Enter the receiving device's IP address." }
        require(port in 1..65535) { "Invalid pairing port." }
        Socket().use { socket ->
            socket.connect(InetSocketAddress(hostAddress, port), CONNECT_TIMEOUT_MS)
            socket.soTimeout = READ_TIMEOUT_MS
            performExchange(socket.getInputStream(), socket.getOutputStream(), invite, AndroidPairingHandshake.Role.INITIATOR)
        }
    }

    /** Responder path; call only after the user starts listening for a pairing request. */
    suspend fun accept(
        port: Int,
        invite: PairingInvite
    ): VerifiedPeer = withContext(Dispatchers.IO) {
        require(port in 1..65535) { "Invalid pairing port." }
        ServerSocket(port).use { server ->
            server.reuseAddress = true
            server.soTimeout = ACCEPT_TIMEOUT_MS
            server.accept().use { socket ->
                socket.soTimeout = READ_TIMEOUT_MS
                performExchange(socket.getInputStream(), socket.getOutputStream(), invite, AndroidPairingHandshake.Role.RESPONDER)
            }
        }
    }

    /**
     * Establishes an authenticated, persistent TCP session. Unlike connect(), this keeps the
     * socket open and returns a record-protected channel for subsequent sync messages.
     */
    suspend fun connectSession(
        hostAddress: String,
        port: Int,
        invite: PairingInvite
    ): AndroidAuthenticatedSyncSession = withContext(Dispatchers.IO) {
        require(hostAddress.isNotBlank()) { "Enter the receiving device's IP address." }
        require(port in 1..65535) { "Invalid pairing port." }
        val socket = Socket()
        activePairingSocket = socket
        try {
            socket.connect(InetSocketAddress(hostAddress, port), CONNECT_TIMEOUT_MS)
            socket.soTimeout = READ_TIMEOUT_MS
            val peer = performExchange(
                socket.getInputStream(), socket.getOutputStream(), invite,
                AndroidPairingHandshake.Role.INITIATOR
            )
            socket.soTimeout = SESSION_READ_TIMEOUT_MS
            try {
                AndroidAuthenticatedSyncSession(
                    socket = socket,
                    peerDeviceId = peer.deviceId,
                    peerFingerprint = peer.identityFingerprint,
                    transport = peer.transport,
                    codec = peer.createRecordCodec()
                ).also { if (activePairingSocket === socket) activePairingSocket = null }
            } finally {
                peer.close()
            }
        } catch (failure: Throwable) {
            runCatching { socket.close() }
            throw failure
        } finally {
            if (activePairingSocket === socket) activePairingSocket = null
        }
    }

    /**
     * Listens for one authenticated pairing request and returns a persistent protected session.
     * The listening socket is closed after accept; the accepted connection remains open.
     */
    suspend fun acceptSession(
        port: Int,
        invite: PairingInvite
    ): AndroidAuthenticatedSyncSession = withContext(Dispatchers.IO) {
        require(port in 1..65535) { "Invalid pairing port." }
        val socket = ServerSocket()
        synchronized(this@AndroidAuthenticatedPairingChannel) {
            check(activeListener == null) { "A secure pairing listener is already active." }
            activeListener = socket
        }
        try {
            socket.reuseAddress = true
            socket.bind(InetSocketAddress(port))
            socket.soTimeout = ACCEPT_TIMEOUT_MS
            val connected = socket.accept()
            activePairingSocket = connected
            try {
                connected.soTimeout = READ_TIMEOUT_MS
                val peer = performExchange(
                    connected.getInputStream(), connected.getOutputStream(), invite,
                    AndroidPairingHandshake.Role.RESPONDER
                )
                connected.soTimeout = SESSION_READ_TIMEOUT_MS
                try {
                    AndroidAuthenticatedSyncSession(
                        socket = connected,
                        peerDeviceId = peer.deviceId,
                        peerFingerprint = peer.identityFingerprint,
                        transport = peer.transport,
                        codec = peer.createRecordCodec()
                    ).also { if (activePairingSocket === connected) activePairingSocket = null }
                } finally {
                    peer.close()
                }
            } catch (failure: Throwable) {
                runCatching { connected.close() }
                throw failure
            } finally {
                if (activePairingSocket === connected) activePairingSocket = null
            }
        } finally {
            synchronized(this@AndroidAuthenticatedPairingChannel) {
                if (activeListener === socket) activeListener = null
            }
            runCatching { socket.close() }
        }
    }

    /** Stops a pending listener and releases a blocking accept(). */
    fun stopListening() {
        val sockets = synchronized(this) {
            val values = activeListener to activePairingSocket
            activeListener = null
            activePairingSocket = null
            values
        }
        runCatching { sockets.first?.close() }
        runCatching { sockets.second?.close() }
    }

    private fun performExchange(
        input: InputStream,
        output: OutputStream,
        invite: PairingInvite,
        role: AndroidPairingHandshake.Role
    ): VerifiedPeer {
        val now = System.currentTimeMillis()
        check(replayGuard.consume(invite, now)) {
            "This pairing invite is expired, invalid, or has already been used on this device."
        }
        val handshake = AndroidPairingHandshake(identityStore, invite.token)
        var derived: AndroidPairingHandshake.DerivedSession? = null
        try {
            val pending = handshake.createHello(role)
            val localWire = handshake.encodeHello(pending.hello)
            val remoteWire: ByteArray
            if (role == AndroidPairingHandshake.Role.INITIATOR) {
                writeFrame(output, localWire)
                remoteWire = readFrame(input, MAX_HELLO_FRAME_BYTES)
            } else {
                remoteWire = readFrame(input, MAX_HELLO_FRAME_BYTES)
                writeFrame(output, localWire)
            }
            localWire.fill(0)

            val remote = handshake.decodeHello(remoteWire)
            remoteWire.fill(0)
            derived = handshake.verifyAndDeriveSessionKey(pending, remote)

            // Both sides send first, then read. This avoids role-dependent deadlock.
            val localConfirmation = handshake.createKeyConfirmation(derived, role)
            writeFrame(output, localConfirmation)
            localConfirmation.fill(0)
            val peerConfirmation = readFrame(input, CONFIRMATION_BYTES)
            try {
                check(handshake.verifyKeyConfirmation(
                    derived,
                    if (role == AndroidPairingHandshake.Role.INITIATOR)
                        AndroidPairingHandshake.Role.RESPONDER
                    else AndroidPairingHandshake.Role.INITIATOR,
                    peerConfirmation
                )) { "The other device did not confirm the authenticated session key." }
            } finally {
                peerConfirmation.fill(0)
            }

            val result = VerifiedPeer(
                deviceId = derived.peerDeviceId,
                identityFingerprint = derived.peerFingerprint,
                transport = "wifi",
                secret = derived.sessionKey.copyOf(),
                transcriptHash = derived.transcriptHash.copyOf(),
                isInitiator = role == AndroidPairingHandshake.Role.INITIATOR
            )
            return result
        } finally {
            derived?.clear()
            handshake.close()
        }
    }

    private fun writeFrame(output: OutputStream, payload: ByteArray) {
        output.write(SyncFrameCodec.encode(payload))
        output.flush()
    }

    private fun readFrame(input: InputStream, maximum: Int): ByteArray {
        val data = DataInputStream(input)
        val header = ByteArray(SyncFrameCodec.HEADER_SIZE)
        data.readFully(header)
        val length = SyncFrameCodec.payloadLength(header)
        require(length <= maximum) { "Pairing message exceeds its protocol limit." }
        val body = ByteArray(length)
        data.readFully(body)
        return try {
            SyncFrameCodec.decode(header + body)
        } finally {
            header.fill(0)
            body.fill(0)
        }
    }

    private companion object {
        const val CONNECT_TIMEOUT_MS = 15_000
        const val ACCEPT_TIMEOUT_MS = 120_000
        const val READ_TIMEOUT_MS = 20_000
        const val SESSION_READ_TIMEOUT_MS = 120_000
        const val MAX_HELLO_FRAME_BYTES = 4096
        const val CONFIRMATION_BYTES = 32
    }
}
