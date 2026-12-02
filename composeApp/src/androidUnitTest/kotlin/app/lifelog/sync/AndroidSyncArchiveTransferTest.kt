package app.lifelog.sync

import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.atomic.AtomicReference
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertNotNull

class AndroidSyncArchiveTransferTest {
    @Test
    fun transfersMultiChunkArchiveThroughEncryptedSession() {
        val key = ByteArray(32) { (it + 11).toByte() }
        val transcript = ByteArray(32) { (it * 5 + 3).toByte() }
        val archive = ByteArray(4 * 1024 * 1024 + 137) { (it * 31).toByte() }
        ServerSocket(0).use { listener ->
            val clientSocket = Socket("127.0.0.1", listener.localPort)
            val serverSocket = listener.accept()
            val sender = AndroidAuthenticatedSyncSession(
                clientSocket, "receiver", "fingerprint", "wifi",
                AndroidSecureSyncRecordCodec(key, transcript, true)
            )
            val receiver = AndroidAuthenticatedSyncSession(
                serverSocket, "sender", "fingerprint", "wifi",
                AndroidSecureSyncRecordCodec(key, transcript, false)
            )
            val received = AtomicReference<ByteArray?>()
            val failure = AtomicReference<Throwable?>()
            val worker = Thread {
                try {
                    received.set(AndroidSyncArchiveTransfer.receiveArchive(receiver))
                    AndroidSyncArchiveTransfer.sendImportReceipt(
                        receiver,
                        SyncImportResult(7, 3, 1, listOf("conflict-1"))
                    )
                } catch (error: Throwable) {
                    failure.set(error)
                }
            }
            try {
                worker.start()
                AndroidSyncArchiveTransfer.sendArchive(sender, archive)
                val receipt = AndroidSyncArchiveTransfer.awaitImportReceipt(sender)
                assertContentEquals(intArrayOf(7, 3, 1), intArrayOf(receipt.importedEntries, receipt.importedFeatureRecords, receipt.conflictingRecords))
                worker.join(30_000)
                assertNotNull(if (worker.isAlive) null else true, "Archive receiver did not finish.")
                failure.get()?.let { throw AssertionError("Archive receive failed.", it) }
                assertContentEquals(archive, received.get())
            } finally {
                sender.close()
                receiver.close()
                worker.join(2_000)
                received.get()?.fill(0)
                archive.fill(0)
                key.fill(0)
                transcript.fill(0)
            }
        }
    }
}
