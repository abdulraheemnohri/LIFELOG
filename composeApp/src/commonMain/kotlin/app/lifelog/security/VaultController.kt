package app.lifelog.security

/**
 * In-memory vault lifecycle boundary.
 *
 * The controller never returns the master-key bytes to callers. It applies an idle timeout
 * whenever an operation is attempted; platform lifecycle observers must still call lock()
 * when the app is backgrounded and schedule a lock at the configured deadline.
 */
enum class VaultState { LOCKED, UNLOCKED }

class VaultController(
    private val vaultManager: VaultManager = VaultManager(),
    private val recordCodec: EncryptedRecordCodec = EncryptedRecordCodec(),
    private val nowMillis: () -> Long,
    idleTimeoutMillis: Long = DEFAULT_IDLE_TIMEOUT_MILLIS
) {
    private var configuredIdleTimeoutMillis: Long = idleTimeoutMillis
    private var session: VaultSession? = null
    private var lastActivityMillis: Long = 0L

    init {
        require(configuredIdleTimeoutMillis > 0) { "Idle timeout must be positive." }
    }

    val state: VaultState
        get() {
            expireIfIdle()
            return if (session == null) VaultState.LOCKED else VaultState.UNLOCKED
        }

    fun create(passphrase: CharArray): ByteArray {
        lock()
        val created = vaultManager.create(passphrase)
        session = created.session
        lastActivityMillis = nowMillis()
        return created.envelope.copyOf()
    }

    fun unlock(passphrase: CharArray, envelope: ByteArray) {
        lock()
        session = vaultManager.unlock(passphrase, envelope)
        lastActivityMillis = nowMillis()
    }


    /** Create a one-time-display recovery key and its encrypted wrapper while unlocked. */
    fun createRecoveryCredential(): Pair<String, ByteArray> =
        vaultManager.createRecoveryCredential(requireSession()).also { lastActivityMillis = nowMillis() }

    /** Unlock from the user-held recovery key and the locally stored encrypted wrapper. */
    fun unlockWithRecoveryCredential(recoveryCredential: CharArray, envelope: ByteArray) {
        lock()
        session = vaultManager.unlockWithRecoveryCredential(recoveryCredential, envelope)
        lastActivityMillis = nowMillis()
    }

    fun lock() {
        session?.destroy()
        session = null
        lastActivityMillis = 0L
    }

    /**
     * Starts a session from a platform-authenticated copy of the existing 256-bit vault key.
     * The caller retains ownership of [masterKey] and must clear it after this call.
     * This is internal so only trusted platform authentication adapters can invoke it.
     */
    internal fun unlockWithMasterKey(masterKey: ByteArray) {
        lock()
        require(masterKey.size == 32) { "Vault master key must be 256 bits." }
        session = VaultSession(masterKey.copyOf())
        lastActivityMillis = nowMillis()
    }

    /** Returns a short-lived key copy for an authenticated platform wrapper only. */
    internal fun copyMasterKeyForPlatform(): ByteArray {
        val active = requireSession()
        lastActivityMillis = nowMillis()
        return active.useKey { it.copyOf() }
    }

    /** Update the timeout used by future expiry checks without changing the last-activity time. */
    fun setIdleTimeoutMillis(timeoutMillis: Long) {
        require(timeoutMillis in MIN_IDLE_TIMEOUT_MILLIS..MAX_IDLE_TIMEOUT_MILLIS) {
            "Idle timeout must be between one minute and one hour."
        }
        configuredIdleTimeoutMillis = timeoutMillis
    }

    /** Call on trusted user interaction to refresh the inactivity deadline. */
    fun touch() {
        requireSession()
        lastActivityMillis = nowMillis()
    }

    fun encryptRecord(table: String, recordId: String, schemaVersion: Int, plaintext: ByteArray): ByteArray =
        withActiveKey { key -> recordCodec.encrypt(key, table, recordId, schemaVersion, plaintext) }

    fun decryptRecord(table: String, recordId: String, schemaVersion: Int, envelope: ByteArray): ByteArray =
        withActiveKey { key -> recordCodec.decrypt(key, table, recordId, schemaVersion, envelope) }

    private fun <T> withActiveKey(block: (ByteArray) -> T): T {
        val active = requireSession()
        return active.useKey { key ->
            val result = block(key)
            lastActivityMillis = nowMillis()
            result
        }
    }

    private fun requireSession(): VaultSession {
        expireIfIdle()
        return session ?: error("Vault is locked. Unlock it before accessing private records.")
    }

    private fun expireIfIdle() {
        val active = session ?: return
        val elapsed = nowMillis() - lastActivityMillis
        if (elapsed < 0L || elapsed >= configuredIdleTimeoutMillis) {
            active.destroy()
            session = null
            lastActivityMillis = 0L
        }
    }

    private companion object {
        const val DEFAULT_IDLE_TIMEOUT_MILLIS = 5 * 60 * 1000L
        const val MIN_IDLE_TIMEOUT_MILLIS = 60 * 1000L
        const val MAX_IDLE_TIMEOUT_MILLIS = 60 * 60 * 1000L
    }
}
