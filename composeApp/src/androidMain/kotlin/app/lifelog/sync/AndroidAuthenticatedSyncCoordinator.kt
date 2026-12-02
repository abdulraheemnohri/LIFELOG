package app.lifelog.sync

import app.lifelog.data.DiaryRepository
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
        userApprovedPeer: Boolean
    ) = withContext(Dispatchers.IO) {
        require(userApprovedPeer) { "Approve the displayed peer fingerprint before syncing." }
        session.approveAndTrust(trustedStore, peerDisplayName, userApproved = true)
        val archive = archiveService.exportArchiveForAuthenticatedSession(repository)
        try {
            AndroidSyncArchiveTransfer.sendArchive(session, archive)
            trustedStore.updateLastSync(session.peerDeviceId, System.currentTimeMillis())
        } finally {
            archive.fill(0)
        }
    }

    suspend fun receiveAndImportDiaryArchive(
        session: AndroidAuthenticatedSyncSession,
        repository: DiaryRepository,
        trustedStore: AndroidTrustedDeviceStore,
        peerDisplayName: String,
        userApprovedPeer: Boolean
    ): SyncImportResult = withContext(Dispatchers.IO) {
        require(userApprovedPeer) { "Approve the displayed peer fingerprint before syncing." }
        session.approveAndTrust(trustedStore, peerDisplayName, userApproved = true)
        val archive = AndroidSyncArchiveTransfer.receiveArchive(session)
        try {
            val result = archiveService.importArchiveFromAuthenticatedSession(repository, archive)
            trustedStore.updateLastSync(session.peerDeviceId, System.currentTimeMillis())
            result
        } finally {
            archive.fill(0)
        }
    }
}
