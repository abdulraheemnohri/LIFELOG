package app.lifelog.sync

enum class SyncState { LOCAL_ONLY, QUEUED, SYNCING, UP_TO_DATE, NEEDS_ATTENTION }

data class SyncStatus(val state: SyncState, val pendingItems: Int = 0, val lastSyncLabel: String = "Never")

/** Sync payloads must be authenticated ciphertext; the relay must not receive vault keys. */
interface EncryptedSyncTransport {
    suspend fun upload(encryptedChanges: List<ByteArray>)
    suspend fun download(): List<ByteArray>
}

/** A device advertised by LIFELOG over the current local network. */
data class NearbySyncPeer(val serviceName: String, val hostAddress: String, val port: Int, val deviceId: String = "")


/** Public identity metadata for a peer explicitly trusted on this installation. */
data class TrustedSyncDevice(
    val deviceId: String,
    val displayName: String,
    val identityFingerprint: String,
    val trustedAtEpochMillis: Long,
    val lastSeenEpochMillis: Long?,
    val lastSyncEpochMillis: Long?,
    val transports: Set<String>
)
