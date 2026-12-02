package app.lifelog.sync

import android.util.Base64
import org.bouncycastle.jce.provider.BouncyCastleProvider
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.Security
import java.security.spec.X509EncodedKeySpec
import javax.crypto.KeyAgreement
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * Cryptographic handshake building block for LIFELOG's future two-device pairing.
 *
 * Both parties prove possession of the short-lived invite token and sign a canonical
 * transcript with their installation Ed25519 identity. A fresh X25519 key agreement
 * then derives a session key. This class does not open sockets, persist trust, or
 * represent user approval; those steps must happen only after peer verification and
 * explicit approval on both devices.
 */
class AndroidPairingHandshake(
    private val identityStore: AndroidDeviceIdentityStore,
    inviteToken: String
) {
    private val token = decodeInviteToken(inviteToken)

    enum class Role { INITIATOR, RESPONDER }

    data class Hello(
        val role: Role,
        val deviceId: String,
        val identityPublicKey: ByteArray,
        val ephemeralPublicKey: ByteArray,
        val nonce: ByteArray,
        val tokenProof: ByteArray,
        val identitySignature: ByteArray
    )

    class Pending internal constructor(
        val hello: Hello,
        internal val ephemeralPrivateKey: PrivateKey
    )

    /** Create one fresh hello. Call once per pairing attempt; never reuse Pending. */
    fun createHello(role: Role): Pending {
        val identity = identityStore.getIdentity()
        val ephemeral = x25519Generator().generateKeyPair()
        val nonce = ByteArray(NONCE_BYTES).also(java.security.SecureRandom()::nextBytes)
        val unsigned = encodeUnsigned(
            role,
            identity.deviceId,
            identity.publicKeyX509,
            ephemeral.public.encoded,
            nonce
        )
        val proof = hmac(token, unsigned)
        val signed = unsigned + proof
        val signature = identityStore.sign(signed)
        val hello = Hello(
            role = role,
            deviceId = identity.deviceId,
            identityPublicKey = identity.publicKeyX509.copyOf(),
            ephemeralPublicKey = ephemeral.public.encoded.copyOf(),
            nonce = nonce,
            tokenProof = proof,
            identitySignature = signature
        )
        unsigned.fill(0)
        signed.fill(0)
        return Pending(hello, ephemeral.private)
    }

    /**
     * Validate the remote hello and derive the same 32-byte session key on both devices.
     * Caller must compare the returned peer fingerprint in UI and obtain local approval
     * before storing trust or using the key for any sync traffic.
     */
    fun verifyAndDeriveSessionKey(local: Pending, remote: Hello): DerivedSession {
        require(local.hello.role != remote.role) { "Pairing roles must be opposite." }
        require(remote.deviceId.matches(Regex("[A-Za-z0-9_-]{8,80}"))) { "Invalid peer device ID." }
        require(remote.identityPublicKey.size in 1..MAX_PUBLIC_KEY_BYTES) { "Invalid peer identity key length." }
        require(remote.ephemeralPublicKey.size in 1..MAX_PUBLIC_KEY_BYTES) { "Invalid peer ephemeral key length." }
        require(remote.nonce.size == NONCE_BYTES) { "Invalid peer nonce." }
        require(remote.tokenProof.size == HMAC_BYTES) { "Invalid invite-token proof." }
        require(remote.identitySignature.size == ED25519_SIGNATURE_BYTES) { "Invalid peer identity signature." }
        require(deriveDeviceId(remote.identityPublicKey) == remote.deviceId) {
            "Peer device ID does not match its identity key."
        }

        val remoteUnsigned = encodeUnsigned(
            remote.role, remote.deviceId, remote.identityPublicKey,
            remote.ephemeralPublicKey, remote.nonce
        )
        val expectedProof = hmac(token, remoteUnsigned)
        require(MessageDigest.isEqual(expectedProof, remote.tokenProof)) {
            "Pairing invite token proof did not match."
        }
        val signed = remoteUnsigned + remote.tokenProof
        require(identityStore.verify(remote.identityPublicKey, signed, remote.identitySignature)) {
            "Peer identity signature is invalid."
        }

        val localHello = local.hello
        val initiator = if (localHello.role == Role.INITIATOR) localHello else remote
        val responder = if (localHello.role == Role.RESPONDER) localHello else remote
        val transcript = encodeTranscript(initiator, responder)

        val remoteKey = keyFactory().generatePublic(X509EncodedKeySpec(remote.ephemeralPublicKey))
        val sharedSecret = KeyAgreement.getInstance("X25519", PROVIDER).run {
            init(local.ephemeralPrivateKey)
            doPhase(remoteKey, true)
            generateSecret()
        }
        try {
            val salt = MessageDigest.getInstance("SHA-256").digest(token + transcript)
            val sessionKey = hkdfSha256(sharedSecret, salt, INFO, SESSION_KEY_BYTES)
            salt.fill(0)
            return DerivedSession(
                sessionKey = sessionKey,
                peerDeviceId = remote.deviceId,
                peerFingerprint = MessageDigest.getInstance("SHA-256")
                    .digest(remote.identityPublicKey).joinToString("") { "%02X".format(it) },
                transcriptHash = MessageDigest.getInstance("SHA-256").digest(transcript)
            )
        } finally {
            sharedSecret.fill(0)
            expectedProof.fill(0)
            remoteUnsigned.fill(0)
            signed.fill(0)
            transcript.fill(0)
        }
    }

    data class DerivedSession(
        /** Secret material; caller must clear after use and must not persist it. */
        val sessionKey: ByteArray,
        val peerDeviceId: String,
        val peerFingerprint: String,
        val transcriptHash: ByteArray
    ) {
        fun clear() {
            sessionKey.fill(0)
            transcriptHash.fill(0)
        }
    }

    private fun encodeUnsigned(
        role: Role,
        deviceId: String,
        identityPublicKey: ByteArray,
        ephemeralPublicKey: ByteArray,
        nonce: ByteArray
    ): ByteArray = ByteArrayOutputStream().use { bytes ->
        DataOutputStream(bytes).use { out ->
            out.write(MAGIC)
            out.writeInt(PROTOCOL_VERSION)
            out.writeByte(role.ordinal)
            out.writeBounded(deviceId.toByteArray(Charsets.US_ASCII), MAX_DEVICE_ID_BYTES)
            out.writeBounded(identityPublicKey, MAX_PUBLIC_KEY_BYTES)
            out.writeBounded(ephemeralPublicKey, MAX_PUBLIC_KEY_BYTES)
            out.writeBounded(nonce, NONCE_BYTES)
        }
        bytes.toByteArray()
    }

    private fun encodeTranscript(initiator: Hello, responder: Hello): ByteArray =
        ByteArrayOutputStream().use { bytes ->
            DataOutputStream(bytes).use { out ->
                out.write(MAGIC)
                out.writeInt(PROTOCOL_VERSION)
                out.writeBounded(encodeUnsigned(
                    initiator.role, initiator.deviceId, initiator.identityPublicKey,
                    initiator.ephemeralPublicKey, initiator.nonce
                ), MAX_HELLO_BYTES)
                out.writeBounded(initiator.tokenProof, HMAC_BYTES)
                out.writeBounded(initiator.identitySignature, ED25519_SIGNATURE_BYTES)
                out.writeBounded(encodeUnsigned(
                    responder.role, responder.deviceId, responder.identityPublicKey,
                    responder.ephemeralPublicKey, responder.nonce
                ), MAX_HELLO_BYTES)
                out.writeBounded(responder.tokenProof, HMAC_BYTES)
                out.writeBounded(responder.identitySignature, ED25519_SIGNATURE_BYTES)
            }
            bytes.toByteArray()
        }

    private fun deriveDeviceId(publicKey: ByteArray): String =
        Base64.encodeToString(
            MessageDigest.getInstance("SHA-256").digest(publicKey).copyOfRange(0, 18),
            Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING
        )

    private fun hmac(key: ByteArray, data: ByteArray): ByteArray =
        Mac.getInstance("HmacSHA256").run {
            init(SecretKeySpec(key, "HmacSHA256"))
            doFinal(data)
        }

    /** Serialize a hello into a bounded, versioned wire message. */
    fun encodeHello(hello: Hello): ByteArray {
        require(hello.deviceId.matches(Regex("[A-Za-z0-9_-]{8,80}")))
        require(hello.identityPublicKey.size in 1..MAX_PUBLIC_KEY_BYTES)
        require(hello.ephemeralPublicKey.size in 1..MAX_PUBLIC_KEY_BYTES)
        require(hello.nonce.size == NONCE_BYTES && hello.tokenProof.size == HMAC_BYTES)
        require(hello.identitySignature.size == ED25519_SIGNATURE_BYTES)
        return ByteArrayOutputStream().use { bytes ->
            DataOutputStream(bytes).use { out ->
                out.write(MAGIC)
                out.writeInt(PROTOCOL_VERSION)
                out.writeByte(hello.role.ordinal)
                out.writeBounded(hello.deviceId.toByteArray(Charsets.US_ASCII), MAX_DEVICE_ID_BYTES)
                out.writeBounded(hello.identityPublicKey, MAX_PUBLIC_KEY_BYTES)
                out.writeBounded(hello.ephemeralPublicKey, MAX_PUBLIC_KEY_BYTES)
                out.writeBounded(hello.nonce, NONCE_BYTES)
                out.writeBounded(hello.tokenProof, HMAC_BYTES)
                out.writeBounded(hello.identitySignature, ED25519_SIGNATURE_BYTES)
            }
            bytes.toByteArray()
        }.also { require(it.size <= MAX_SERIALIZED_HELLO_BYTES) }
    }

    /** Strict parser: bounded fields, exact protocol version and no trailing bytes. */
    fun decodeHello(encoded: ByteArray): Hello {
        require(encoded.size in 1..MAX_SERIALIZED_HELLO_BYTES) { "Invalid pairing hello size." }
        java.io.DataInputStream(java.io.ByteArrayInputStream(encoded)).use { input ->
            val magic = ByteArray(MAGIC.size).also(input::readFully)
            require(magic.contentEquals(MAGIC)) { "Invalid pairing hello magic." }
            require(input.readInt() == PROTOCOL_VERSION) { "Unsupported pairing protocol version." }
            val roleIndex = input.readUnsignedByte()
            require(roleIndex in Role.values().indices) { "Invalid pairing role." }
            val role = Role.values()[roleIndex]
            val idBytes = input.readBounded(MAX_DEVICE_ID_BYTES)
            val id = try { idBytes.toString(Charsets.US_ASCII) } finally { idBytes.fill(0) }
            require(id.matches(Regex("[A-Za-z0-9_-]{8,80}"))) { "Invalid pairing device ID." }
            val identity = input.readBounded(MAX_PUBLIC_KEY_BYTES)
            val ephemeral = input.readBounded(MAX_PUBLIC_KEY_BYTES)
            val nonce = input.readBounded(NONCE_BYTES)
            val proof = input.readBounded(HMAC_BYTES)
            val signature = input.readBounded(ED25519_SIGNATURE_BYTES)
            require(identity.isNotEmpty() && ephemeral.isNotEmpty()) { "Missing pairing public key." }
            require(nonce.size == NONCE_BYTES && proof.size == HMAC_BYTES &&
                signature.size == ED25519_SIGNATURE_BYTES) { "Invalid pairing hello field length." }
            require(input.read() == -1) { "Unexpected trailing pairing hello bytes." }
            return Hello(role, id, identity, ephemeral, nonce, proof, signature)
        }
    }

    /** HMAC confirmation proves the peer derived the same session key. */
    fun createKeyConfirmation(session: DerivedSession, role: Role): ByteArray =
        hmac(session.sessionKey, CONFIRM_PREFIX + byteArrayOf(role.ordinal.toByte()) + session.transcriptHash)

    fun verifyKeyConfirmation(session: DerivedSession, peerRole: Role, confirmation: ByteArray): Boolean {
        if (confirmation.size != HMAC_BYTES) return false
        val expected = createKeyConfirmation(session, peerRole)
        return try { MessageDigest.isEqual(expected, confirmation) } finally { expected.fill(0) }
    }

    /** RFC 5869 HKDF-SHA256. */
    private fun hkdfSha256(ikm: ByteArray, salt: ByteArray, info: ByteArray, length: Int): ByteArray {
        require(length in 1..(255 * HASH_BYTES))
        val prk = hmac(salt, ikm)
        val output = ByteArray(length)
        var previous = ByteArray(0)
        var offset = 0
        var counter = 1
        try {
            while (offset < length) {
                val blockInput = previous + info + byteArrayOf(counter.toByte())
                val block = hmac(prk, blockInput)
                blockInput.fill(0)
                previous.fill(0)
                previous = block
                val copy = minOf(block.size, length - offset)
                block.copyInto(output, offset, 0, copy)
                offset += copy
                counter++
            }
            return output
        } finally {
            prk.fill(0)
            previous.fill(0)
        }
    }

    private fun DataOutputStream.writeBounded(value: ByteArray, max: Int) {
        require(value.isNotEmpty() && value.size <= max) { "Handshake field exceeds its size limit." }
        writeInt(value.size)
        write(value)
    }

    private fun java.io.DataInputStream.readBounded(max: Int): ByteArray {
        val size = readInt()
        require(size in 1..max) { "Pairing field length exceeds its limit." }
        return ByteArray(size).also(::readFully)
    }

    private fun x25519Generator(): KeyPairGenerator {
        ensureProvider()
        return KeyPairGenerator.getInstance("X25519", PROVIDER)
    }

    private fun keyFactory(): java.security.KeyFactory {
        ensureProvider()
        return java.security.KeyFactory.getInstance("X25519", PROVIDER)
    }

    private fun ensureProvider() {
        if (Security.getProvider(PROVIDER) == null) Security.addProvider(BouncyCastleProvider())
    }

    private fun decodeInviteToken(value: String): ByteArray {
        require(PairingInviteCodec.isValidToken(value)) { "A valid 128-bit pairing invite is required." }
        val decoded = Base64.decode(value, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
        require(decoded.size == INVITE_TOKEN_BYTES) { "Invalid pairing invite token entropy." }
        return decoded
    }

    fun close() {
        token.fill(0)
    }

    private companion object {
        const val PROVIDER = "BC"
        const val PROTOCOL_VERSION = 1
        const val NONCE_BYTES = 32
        const val HMAC_BYTES = 32
        const val ED25519_SIGNATURE_BYTES = 64
        const val INVITE_TOKEN_BYTES = 16
        const val SESSION_KEY_BYTES = 32
        const val HASH_BYTES = 32
        const val MAX_DEVICE_ID_BYTES = 80
        const val MAX_PUBLIC_KEY_BYTES = 256
        const val MAX_HELLO_BYTES = 1024
        val MAGIC = "LIFELOG-PAIR-HANDSHAKE".toByteArray(Charsets.US_ASCII)
        val INFO = "LIFELOG-SYNC-SESSION-V1".toByteArray(Charsets.US_ASCII)
        val CONFIRM_PREFIX = "LIFELOG-KEY-CONFIRM-V1".toByteArray(Charsets.US_ASCII)
        const val MAX_SERIALIZED_HELLO_BYTES = 4096
    }
}
