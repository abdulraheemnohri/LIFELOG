package app.lifelog.sync

import app.lifelog.data.DiaryRepository
import app.lifelog.security.AndroidAttachmentRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Explicit-approval boundary for authenticated archive transfer.
 *
 * The UI must show peerFingerprint to the user and obtain a positive approval before calling
 * either operation. No transfer or trust persistence occurs when approval is false.
 */
class AndroidAuthenticatedSyncCoordinator(
    private val archiveService: AndroidSyncArchiveService = AndroidSyncArchiveService()
) {
    suspend fun sendDiaryArchive(
        session: AndroidAuthenticatedSyncSession,
        repository: DiaryRepository,
        trustedStore: AndroidTrustedDeviceStore,
        peerDisplayName: String,
        userApprovedPeer: Boolean,
        attachmentRepository: AndroidAttachmentRepository? = null
    ) = withContext(Dispatchers.IO) {
        require(userApprovedPeer) { "Approve the displayed peer fingerprint before syncing." }
        exchangeMutualApproval(session, MODE_SEND)
        val archive = archiveService.exportArchiveForAuthenticatedSession(repository, attachmentRepository)
        try {
            AndroidSyncArchiveTransfer.sendArchive(session, archive)
            val receipt = AndroidSyncArchiveTransfer.awaitImportReceipt(session)
            session.approveAndTrust(trustedStore, peerDisplayName, userApproved = true)
            trustedStore.updateLastSync(session.peerDeviceId, System.currentTimeMillis())
            receipt
        } finally {
            archive.fill(0)
        }
    }

    suspend fun receiveAndImportDiaryArchive(
        session: AndroidAuthenticatedSyncSession,
        repository: DiaryRepository,
        trustedStore: AndroidTrustedDeviceStore,
        peerDisplayName: String,
        userApprovedPeer: Boolean,
        attachmentRepository: AndroidAttachmentRepository? = null
    ): SyncImportResult = withContext(Dispatchers.IO) {
        require(userApprovedPeer) { "Approve the displayed peer fingerprint before syncing." }
        exchangeMutualApproval(session, MODE_RECEIVE)
        val archive = AndroidSyncArchiveTransfer.receiveArchive(session)
        try {
            val result = try {
                archiveService.importArchiveFromAuthenticatedSession(repository, archive, attachmentRepository)
            } catch (failure: Throwable) {
                runCatching { AndroidSyncArchiveTransfer.sendImportReceipt(session, null) }
                throw failure
            }
            AndroidSyncArchiveTransfer.sendImportReceipt(session, result)
            session.approveAndTrust(trustedStore, peerDisplayName, userApproved = true)
            trustedStore.updateLastSync(session.peerDeviceId, System.currentTimeMillis())
            result
        } finally {
            archive.fill(0)
        }
    }
    /**
     * Both devices must approve and choose complementary transfer directions before any
     * diary archive is sent. Each side sends first, then receives, avoiding deadlock.
     */
    private fun exchangeMutualApproval(
        session: AndroidAuthenticatedSyncSession,
        localMode: Byte
    ) {
        val message = APPROVAL_MAGIC + byteArrayOf(localMode)
        try {
            session.send(message)
        } finally {
            message.fill(0)
        }
        val remote = session.receive()
        try {
            require(remote.size == APPROVAL_MAGIC.size + 1) {
                "Peer approval message has an invalid length."
            }
            val magic = remote.copyOfRange(0, APPROVAL_MAGIC.size)
            try {
                require(magic.contentEquals(APPROVAL_MAGIC)) {
                    "Peer did not send a valid sync approval."
                }
            } finally {
                magic.fill(0)
            }
            val remoteMode = remote.last()
            require(
                (localMode == MODE_SEND && remoteMode == MODE_RECEIVE) ||
                    (localMode == MODE_RECEIVE && remoteMode == MODE_SEND)
            ) {
                "Both devices must approve and choose opposite transfer directions."
            }
        } finally {
            remote.fill(0)
        }
    }

    private companion object {
        val APPROVAL_MAGIC = "LFAPR1".encodeToByteArray()
        const val MODE_SEND: Byte = 1
        const val MODE_RECEIVE: Byte = 2
    }

}
