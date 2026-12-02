package app.lifelog.sync

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest

/**
 * Stop-and-wait archive transfer over an authenticated, record-encrypted TCP session.
 *
 * Chunks are individually protected by the session's AES-GCM record layer. A SHA-256 digest
 * detects transfer truncation/reassembly mistakes before import. This class does not import
 * records, approve peers, or persist transfer state.
 */
data class SyncImportReceipt(val importedEntries: Int, val importedFeatureRecords: Int, val conflictingRecords: Int)

object AndroidSyncArchiveTransfer {
    private val manifestMagic = "LFTX1".encodeToByteArray()
    private val chunkMagic = "LFCH1".encodeToByteArray()
    private val finishMagic = "LFFN1".encodeToByteArray()
    private val ackMagic = "LFACK".encodeToByteArray()

    private const val DIGEST_BYTES = 32
    private const val MAX_ARCHIVE_BYTES = 128 * 1024 * 1024
    private const val CHUNK_BYTES = 4 * 1024 * 1024
    private const val ACK_READY: Byte = 1
    private const val ACK_CHUNK: Byte = 2
    private const val ACK_DONE: Byte = 3

    /** Sends an archive and waits for receiver confirmation after each chunk and final digest. */
    fun sendArchive(session: AndroidAuthenticatedSyncSession, archive: ByteArray) {
        require(archive.isNotEmpty() && archive.size <= MAX_ARCHIVE_BYTES) {
            "Sync archive must be between 1 byte and 128 MiB."
        }
        val digest = MessageDigest.getInstance("SHA-256").digest(archive)
        val chunkCount = (archive.size + CHUNK_BYTES - 1) / CHUNK_BYTES
        val manifest = ByteBuffer.allocate(manifestMagic.size + 8 + 4 + DIGEST_BYTES)
            .order(ByteOrder.BIG_ENDIAN)
            .put(manifestMagic)
            .putLong(archive.size.toLong())
            .putInt(chunkCount)
            .put(digest)
            .array()
        try {
            session.send(manifest)
            expectAck(session, ACK_READY, -1)

            var offset = 0
            for (index in 0 until chunkCount) {
                val count = minOf(CHUNK_BYTES, archive.size - offset)
                val message = ByteBuffer.allocate(chunkMagic.size + 4 + 4 + count)
                    .order(ByteOrder.BIG_ENDIAN)
                    .put(chunkMagic)
                    .putInt(index)
                    .putInt(count)
                    .put(archive, offset, count)
                    .array()
                try {
                    session.send(message)
                    expectAck(session, ACK_CHUNK, index)
                } finally {
                    message.fill(0)
                }
                offset += count
            }

            val finish = finishMagic + digest
            try {
                session.send(finish)
                expectAck(session, ACK_DONE, -1)
            } finally {
                finish.fill(0)
            }
        } finally {
            manifest.fill(0)
            digest.fill(0)
        }
    }

    /**
     * Receives a complete archive. The returned bytes are plaintext and must be cleared after
     * import. No repository writes occur in this method.
     */
    fun receiveArchive(session: AndroidAuthenticatedSyncSession): ByteArray {
        val manifest = session.receive()
        var archive: ByteArray? = null
        var expectedDigestToClear: ByteArray? = null
        try {
            require(manifest.size == manifestMagic.size + 8 + 4 + DIGEST_BYTES) {
                "Invalid sync archive manifest size."
            }
            val input = ByteBuffer.wrap(manifest).order(ByteOrder.BIG_ENDIAN)
            val magic = ByteArray(manifestMagic.size)
            input.get(magic)
            require(MessageDigest.isEqual(magic, manifestMagic)) { "Invalid sync archive manifest." }
            val sizeLong = input.long
            val chunkCount = input.int
            val expectedDigest = ByteArray(DIGEST_BYTES).also(input::get)
            expectedDigestToClear = expectedDigest
            require(sizeLong in 1..MAX_ARCHIVE_BYTES.toLong()) { "Incoming sync archive size is invalid." }
            val size = sizeLong.toInt()
            val expectedChunks = (size + CHUNK_BYTES - 1) / CHUNK_BYTES
            require(chunkCount == expectedChunks) { "Incoming sync archive chunk count is invalid." }
            val output = ByteArray(size)
            archive = output
            sendAck(session, ACK_READY, -1)

            var offset = 0
            for (index in 0 until chunkCount) {
                val message = session.receive()
                try {
                    require(message.size >= chunkMagic.size + 8) { "Sync archive chunk is truncated." }
                    val chunk = ByteBuffer.wrap(message).order(ByteOrder.BIG_ENDIAN)
                    val chunkHeader = ByteArray(chunkMagic.size)
                    chunk.get(chunkHeader)
                    require(MessageDigest.isEqual(chunkHeader, chunkMagic)) { "Invalid sync archive chunk." }
                    require(chunk.int == index) { "Sync archive chunk order is invalid." }
                    val count = chunk.int
                    val expectedCount = minOf(CHUNK_BYTES, size - offset)
                    require(count == expectedCount && chunk.remaining() == count) {
                        "Sync archive chunk length is invalid."
                    }
                    chunk.get(output, offset, count)
                    offset += count
                } finally {
                    message.fill(0)
                }
                sendAck(session, ACK_CHUNK, index)
            }

            require(offset == size) { "Sync archive transfer ended early." }
            val finish = session.receive()
            try {
                require(finish.size == finishMagic.size + DIGEST_BYTES) { "Invalid sync archive completion record." }
                val finishMagicRead = finish.copyOfRange(0, finishMagic.size)
                require(MessageDigest.isEqual(finishMagicRead, finishMagic)) { "Invalid sync archive completion marker." }
                val finishDigest = finish.copyOfRange(finishMagic.size, finish.size)
                val actualDigest = MessageDigest.getInstance("SHA-256").digest(archive)
                try {
                    require(
                        MessageDigest.isEqual(expectedDigest, finishDigest) &&
                            MessageDigest.isEqual(expectedDigest, actualDigest)
                    ) { "Sync archive digest verification failed." }
                } finally {
                    finishMagicRead.fill(0)
                    finishDigest.fill(0)
                    actualDigest.fill(0)
                    expectedDigest.fill(0)
                }
            } finally {
                finish.fill(0)
            }
            sendAck(session, ACK_DONE, -1)
            archive = null
            return output
        } catch (failure: Throwable) {
            archive?.fill(0)
            throw failure
        } finally {
            expectedDigestToClear?.fill(0)
            manifest.fill(0)
        }
    }

    /** Receiver sends an application-level receipt only after repository import succeeds. */
    fun sendImportReceipt(session: AndroidAuthenticatedSyncSession, result: SyncImportResult?) {
        val payload = ByteBuffer.allocate(ackMagic.size + 1 + 12)
            .order(ByteOrder.BIG_ENDIAN)
            .put(ackMagic)
            .put(if (result == null) 0.toByte() else 1.toByte())
            .putInt(result?.importedEntries ?: 0)
            .putInt(result?.importedFeatureRecords ?: 0)
            .putInt(result?.conflictingRecordIds?.size ?: 0)
            .array()
        try {
            session.send(payload)
        } finally {
            payload.fill(0)
        }
    }

    /** Sender waits for a repository-level receipt; transport delivery alone is not enough. */
    fun awaitImportReceipt(session: AndroidAuthenticatedSyncSession): SyncImportReceipt {
        val payload = session.receive()
        try {
            require(payload.size == ackMagic.size + 1 + 12) { "Invalid sync import receipt." }
            val input = ByteBuffer.wrap(payload).order(ByteOrder.BIG_ENDIAN)
            val magic = ByteArray(ackMagic.size)
            input.get(magic)
            require(MessageDigest.isEqual(magic, ackMagic)) { "Invalid sync import receipt." }
            val success = input.get().toInt() == 1
            val entries = input.int
            val features = input.int
            val conflicts = input.int
            require(entries >= 0 && features >= 0 && conflicts >= 0) { "Invalid sync import receipt counts." }
            require(success || (entries == 0 && features == 0 && conflicts == 0)) {
                "Failed import receipt contains unexpected counts."
            }
            require(success) { "The receiving device could not import the archive." }
            return SyncImportReceipt(entries, features, conflicts)
        } finally {
            payload.fill(0)
        }
    }

    private fun sendAck(session: AndroidAuthenticatedSyncSession, status: Byte, index: Int) {
        val ack = ByteBuffer.allocate(ackMagic.size + 1 + 4)
            .order(ByteOrder.BIG_ENDIAN)
            .put(ackMagic)
            .put(status)
            .putInt(index)
            .array()
        try {
            session.send(ack)
        } finally {
            ack.fill(0)
        }
    }

    private fun expectAck(session: AndroidAuthenticatedSyncSession, status: Byte, index: Int) {
        val ack = session.receive()
        try {
            require(ack.size == ackMagic.size + 1 + 4) { "Invalid sync archive acknowledgement." }
            val input = ByteBuffer.wrap(ack).order(ByteOrder.BIG_ENDIAN)
            val magic = ByteArray(ackMagic.size)
            input.get(magic)
            require(MessageDigest.isEqual(magic, ackMagic)) { "Invalid sync archive acknowledgement." }
            require(input.get() == status && input.int == index) {
                "Sync archive peer acknowledgement does not match the transfer state."
            }
            magic.fill(0)
        } finally {
            ack.fill(0)
        }
    }
}
