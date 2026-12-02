package app.lifelog.sync

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream

/** Platform-neutral bounded pairing hello wire format (v1). */
data class PairingHelloWire(
    val role: Int,
    val deviceId: String,
    val identityPublicKey: ByteArray,
    val ephemeralPublicKey: ByteArray,
    val nonce: ByteArray,
    val tokenProof: ByteArray,
    val identitySignature: ByteArray
)

object PairingHelloWireCodec {
    private val MAGIC = "LIFELOG-PAIR-HANDSHAKE".encodeToByteArray()
    private const val VERSION = 1
    const val NONCE_BYTES = 32
    const val PROOF_BYTES = 32
    const val SIGNATURE_BYTES = 64
    const val MAX_ID_BYTES = 80
    const val MAX_PUBLIC_KEY_BYTES = 256
    const val MAX_MESSAGE_BYTES = 4096

    fun encode(value: PairingHelloWire): ByteArray {
        require(value.role in 0..1) { "Invalid pairing role." }
        require(value.deviceId.matches(Regex("[A-Za-z0-9_-]{8,80}"))) { "Invalid pairing device ID." }
        require(value.identityPublicKey.size in 1..MAX_PUBLIC_KEY_BYTES)
        require(value.ephemeralPublicKey.size in 1..MAX_PUBLIC_KEY_BYTES)
        require(value.nonce.size == NONCE_BYTES)
        require(value.tokenProof.size == PROOF_BYTES)
        require(value.identitySignature.size == SIGNATURE_BYTES)
        return ByteArrayOutputStream().use { bytes ->
            DataOutputStream(bytes).use { out ->
                out.write(MAGIC)
                out.writeInt(VERSION)
                out.writeByte(value.role)
                out.writeBounded(value.deviceId.encodeToByteArray(), MAX_ID_BYTES)
                out.writeBounded(value.identityPublicKey, MAX_PUBLIC_KEY_BYTES)
                out.writeBounded(value.ephemeralPublicKey, MAX_PUBLIC_KEY_BYTES)
                out.writeBounded(value.nonce, NONCE_BYTES)
                out.writeBounded(value.tokenProof, PROOF_BYTES)
                out.writeBounded(value.identitySignature, SIGNATURE_BYTES)
            }
            bytes.toByteArray()
        }.also { require(it.size <= MAX_MESSAGE_BYTES) }
    }

    fun decode(encoded: ByteArray): PairingHelloWire {
        require(encoded.size in 1..MAX_MESSAGE_BYTES) { "Invalid pairing hello size." }
        DataInputStream(ByteArrayInputStream(encoded)).use { input ->
            val magic = ByteArray(MAGIC.size).also(input::readFully)
            require(magic.contentEquals(MAGIC)) { "Invalid pairing hello magic." }
            require(input.readInt() == VERSION) { "Unsupported pairing protocol version." }
            val role = input.readUnsignedByte()
            require(role in 0..1) { "Invalid pairing role." }
            val idBytes = input.readBounded(MAX_ID_BYTES)
            val id = try { idBytes.decodeToString() } finally { idBytes.fill(0) }
            require(id.matches(Regex("[A-Za-z0-9_-]{8,80}"))) { "Invalid pairing device ID." }
            val identity = input.readBounded(MAX_PUBLIC_KEY_BYTES)
            val ephemeral = input.readBounded(MAX_PUBLIC_KEY_BYTES)
            val nonce = input.readBounded(NONCE_BYTES)
            val proof = input.readBounded(PROOF_BYTES)
            val signature = input.readBounded(SIGNATURE_BYTES)
            require(input.read() == -1) { "Unexpected trailing pairing hello bytes." }
            return PairingHelloWire(role, id, identity, ephemeral, nonce, proof, signature)
        }
    }

    private fun DataOutputStream.writeBounded(bytes: ByteArray, max: Int) {
        require(bytes.isNotEmpty() && bytes.size <= max) { "Pairing field exceeds its size limit." }
        writeInt(bytes.size); write(bytes)
    }

    private fun DataInputStream.readBounded(max: Int): ByteArray {
        val size = readInt()
        require(size in 1..max) { "Pairing field length exceeds its limit." }
        return ByteArray(size).also(::readFully)
    }
}
