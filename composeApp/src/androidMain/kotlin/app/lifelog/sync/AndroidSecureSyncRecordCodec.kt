package app.lifelog.sync

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Ordered, replay-resistant AES-256-GCM record protection for an authenticated pairing session.
 *
 * Each direction has a distinct nonce prefix derived from the ephemeral session key. AAD binds
 * every record to the verified handshake transcript, direction and sequence number. The caller
 * must still put each encoded record inside SyncFrameCodec framing when sending it on a stream.
 *
 * This codec is deliberately in-memory only: it never persists session keys or plaintext.
 */
class AndroidSecureSyncRecordCodec(
    sessionKey: ByteArray,
    transcriptHash: ByteArray,
    isInitiator: Boolean
) : AutoCloseable {
    private val key = sessionKey.copyOf()
    private val transcript = transcriptHash.copyOf()
    private val sendDirection = if (isInitiator) INITIATOR_TO_RESPONDER else RESPONDER_TO_INITIATOR
    private val receiveDirection = if (isInitiator) RESPONDER_TO_INITIATOR else INITIATOR_TO_RESPONDER
    private val sendPrefix: ByteArray
    private val receivePrefix: ByteArray
    private var nextSendSequence = 0L
    private var nextReceiveSequence = 0L
    private var closed = false

    init {
        require(key.size == KEY_BYTES) { "Session key must be 256 bits." }
        require(transcript.size == HASH_BYTES) { "Handshake transcript hash must be SHA-256." }
        sendPrefix = noncePrefix(key, sendDirection)
        receivePrefix = noncePrefix(key, receiveDirection)
    }

    @Synchronized
    fun seal(plaintext: ByteArray): ByteArray {
        checkOpen()
        require(plaintext.isNotEmpty() && plaintext.size <= MAX_PLAINTEXT_BYTES) {
            "Sync record must be between 1 byte and 8 MiB."
        }
        check(nextSendSequence != Long.MAX_VALUE) { "Sync send sequence exhausted; pair again." }
        val sequence = nextSendSequence
        val nonce = nonce(sendPrefix, sequence)
        val aad = associatedData(sendDirection, sequence)
        return try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(TAG_BITS, nonce))
            cipher.updateAAD(aad)
            val ciphertext = cipher.doFinal(plaintext)
            val result = ByteBuffer.allocate(HEADER_BYTES + ciphertext.size)
                .order(ByteOrder.BIG_ENDIAN)
                .put(MAGIC)
                .putLong(sequence)
                .put(ciphertext)
                .array()
            ciphertext.fill(0)
            nextSendSequence++
            result
        } finally {
            nonce.fill(0)
            aad.fill(0)
        }
    }

    /**
     * Opens exactly the next expected record. Replays, gaps, truncation, oversized payloads,
     * cross-session records and tampering all fail closed.
     */
    @Synchronized
    fun open(record: ByteArray): ByteArray {
        checkOpen()
        require(record.size in (HEADER_BYTES + TAG_BYTES)..(HEADER_BYTES + MAX_PLAINTEXT_BYTES + TAG_BYTES)) {
            "Encrypted sync record length is invalid."
        }
        val input = ByteBuffer.wrap(record).order(ByteOrder.BIG_ENDIAN)
        val magic = ByteArray(MAGIC.size)
        input.get(magic)
        require(MessageDigest.isEqual(magic, MAGIC)) { "Invalid encrypted sync record header." }
        val sequence = input.long
        require(sequence == nextReceiveSequence) { "Sync record was replayed or arrived out of order." }
        check(nextReceiveSequence != Long.MAX_VALUE) { "Sync receive sequence exhausted; pair again." }
        val ciphertext = ByteArray(input.remaining()).also(input::get)
        val nonce = nonce(receivePrefix, sequence)
        val aad = associatedData(receiveDirection, sequence)
        return try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(TAG_BITS, nonce))
            cipher.updateAAD(aad)
            val plaintext = cipher.doFinal(ciphertext)
            nextReceiveSequence++
            plaintext
        } finally {
            magic.fill(0)
            ciphertext.fill(0)
            nonce.fill(0)
            aad.fill(0)
        }
    }

    private fun nonce(prefix: ByteArray, sequence: Long): ByteArray =
        ByteBuffer.allocate(NONCE_BYTES).order(ByteOrder.BIG_ENDIAN).put(prefix).putLong(sequence).array()

    private fun associatedData(direction: Byte, sequence: Long): ByteArray =
        ByteBuffer.allocate(transcript.size + 1 + Long.SIZE_BYTES)
            .order(ByteOrder.BIG_ENDIAN)
            .put(transcript)
            .put(direction)
            .putLong(sequence)
            .array()

    private fun noncePrefix(secret: ByteArray, direction: Byte): ByteArray {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(secret, "HmacSHA256"))
        val label = PREFIX_LABEL + byteArrayOf(direction)
        val digest = mac.doFinal(label)
        return try { digest.copyOfRange(0, NONCE_PREFIX_BYTES) }
        finally {
            digest.fill(0)
            label.fill(0)
        }
    }

    private fun checkOpen() = check(!closed) { "Sync record codec is closed." }

    @Synchronized
    override fun close() {
        if (closed) return
        closed = true
        key.fill(0)
        transcript.fill(0)
        sendPrefix.fill(0)
        receivePrefix.fill(0)
    }

    private companion object {
        val MAGIC = "LSREC1".toByteArray(Charsets.US_ASCII)
        val PREFIX_LABEL = "LIFELOG-SYNC-NONCE-PREFIX-V1".toByteArray(Charsets.US_ASCII)
        const val KEY_BYTES = 32
        const val HASH_BYTES = 32
        const val NONCE_BYTES = 12
        const val NONCE_PREFIX_BYTES = 4
        const val TAG_BITS = 128
        const val TAG_BYTES = 16
        const val HEADER_BYTES = 14
        const val MAX_PLAINTEXT_BYTES = 8 * 1024 * 1024
        const val INITIATOR_TO_RESPONDER: Byte = 1
        const val RESPONDER_TO_INITIATOR: Byte = 2
    }
}
