package app.lifelog.sync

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
    private val magic = "LIFELOG-PAIR-HANDSHAKE".encodeToByteArray()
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
        val id = value.deviceId.encodeToByteArray()
        val fields = listOf(id, value.identityPublicKey, value.ephemeralPublicKey, value.nonce, value.tokenProof, value.identitySignature)
        val size = magic.size + 4 + 1 + fields.sumOf { 4 + it.size }
        require(size <= MAX_MESSAGE_BYTES)
        val output = ByteArray(size)
        var offset = 0
        magic.copyInto(output, offset); offset += magic.size
        offset = writeInt(output, offset, VERSION)
        output[offset++] = value.role.toByte()
        fields.forEach { field ->
            offset = writeInt(output, offset, field.size)
            field.copyInto(output, offset); offset += field.size
        }
        return output
    }

    fun decode(encoded: ByteArray): PairingHelloWire {
        require(encoded.size in 1..MAX_MESSAGE_BYTES) { "Invalid pairing hello size." }
        var offset = 0
        require(encoded.size >= magic.size && encoded.copyOfRange(0, magic.size).contentEquals(magic)) {
            "Invalid pairing hello magic."
        }
        offset += magic.size
        val version = readInt(encoded, offset); offset += 4
        require(version == VERSION) { "Unsupported pairing protocol version." }
        require(offset < encoded.size) { "Truncated pairing role." }
        val role = encoded[offset++].toInt() and 0xff
        require(role in 0..1) { "Invalid pairing role." }
        val idBytes = readField(encoded, offset, MAX_ID_BYTES); offset = idBytes.second
        val id = idBytes.first.decodeToString()
        require(id.matches(Regex("[A-Za-z0-9_-]{8,80}"))) { "Invalid pairing device ID." }
        val identity = readField(encoded, offset, MAX_PUBLIC_KEY_BYTES); offset = identity.second
        val ephemeral = readField(encoded, offset, MAX_PUBLIC_KEY_BYTES); offset = ephemeral.second
        val nonce = readField(encoded, offset, NONCE_BYTES); offset = nonce.second
        val proof = readField(encoded, offset, PROOF_BYTES); offset = proof.second
        val signature = readField(encoded, offset, SIGNATURE_BYTES); offset = signature.second
        require(identity.first.isNotEmpty() && ephemeral.first.isNotEmpty())
        require(nonce.first.size == NONCE_BYTES && proof.first.size == PROOF_BYTES &&
            signature.first.size == SIGNATURE_BYTES)
        require(offset == encoded.size) { "Unexpected trailing pairing hello bytes." }
        return PairingHelloWire(role, id, identity.first, ephemeral.first, nonce.first, proof.first, signature.first)
    }

    private fun writeInt(output: ByteArray, offset: Int, value: Int): Int {
        output[offset] = (value ushr 24).toByte()
        output[offset + 1] = (value ushr 16).toByte()
        output[offset + 2] = (value ushr 8).toByte()
        output[offset + 3] = value.toByte()
        return offset + 4
    }

    private fun readInt(input: ByteArray, offset: Int): Int {
        require(offset >= 0 && offset + 4 <= input.size) { "Truncated pairing field length." }
        return ((input[offset].toInt() and 0xff) shl 24) or
            ((input[offset + 1].toInt() and 0xff) shl 16) or
            ((input[offset + 2].toInt() and 0xff) shl 8) or
            (input[offset + 3].toInt() and 0xff)
    }

    private fun readField(input: ByteArray, offset: Int, max: Int): Pair<ByteArray, Int> {
        val size = readInt(input, offset)
        require(size in 1..max) { "Pairing field length exceeds its limit." }
        val start = offset + 4
        require(start >= offset && start + size >= start && start + size <= input.size) {
            "Truncated pairing field."
        }
        return input.copyOfRange(start, start + size) to (start + size)
    }
}
