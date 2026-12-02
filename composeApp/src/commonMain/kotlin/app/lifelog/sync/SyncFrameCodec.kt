package app.lifelog.sync

/**
 * Portable version-1 transport frame shared by Android and future desktop clients.
 *
 * Layout: ASCII "LSYNC1" (6 bytes), unsigned-by-contract 32-bit big-endian payload length,
 * then exactly that many opaque bytes. The payload is expected to be authenticated ciphertext;
 * framing does not provide encryption, peer authentication, replay protection or approval.
 */
object SyncFrameCodec {
    private val MAGIC = byteArrayOf(0x4c, 0x53, 0x59, 0x4e, 0x43, 0x31)
    const val HEADER_SIZE = 10
    const val MAX_PAYLOAD_BYTES = 128 * 1024 * 1024

    fun encode(payload: ByteArray): ByteArray {
        require(payload.isNotEmpty() && payload.size <= MAX_PAYLOAD_BYTES) {
            "Sync payload must be between 1 byte and 128 MiB."
        }
        val result = ByteArray(HEADER_SIZE + payload.size)
        MAGIC.copyInto(result, 0)
        val length = payload.size
        result[6] = (length ushr 24).toByte()
        result[7] = (length ushr 16).toByte()
        result[8] = (length ushr 8).toByte()
        result[9] = length.toByte()
        payload.copyInto(result, HEADER_SIZE)
        return result
    }

    fun payloadLength(header: ByteArray): Int {
        require(header.size == HEADER_SIZE) { "Sync frame header is truncated." }
        for (i in MAGIC.indices) {
            require(header[i] == MAGIC[i]) { "Peer did not send a LIFELOG sync frame." }
        }
        val length = ((header[6].toInt() and 0xff) shl 24) or
            ((header[7].toInt() and 0xff) shl 16) or
            ((header[8].toInt() and 0xff) shl 8) or
            (header[9].toInt() and 0xff)
        require(length in 1..MAX_PAYLOAD_BYTES) { "Incoming sync frame size is invalid." }
        return length
    }

    fun decode(frame: ByteArray): ByteArray {
        require(frame.size >= HEADER_SIZE) { "Sync frame header is truncated." }
        val length = payloadLength(frame.copyOfRange(0, HEADER_SIZE))
        require(frame.size == HEADER_SIZE + length) { "Sync frame length does not match its payload." }
        return frame.copyOfRange(HEADER_SIZE, frame.size)
    }
}
