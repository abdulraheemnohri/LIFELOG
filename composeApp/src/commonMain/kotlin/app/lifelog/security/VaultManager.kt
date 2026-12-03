package app.lifelog.security

/**
 * Versioned passphrase-wrapped random vault master key.
 * This is the cryptographic core only; it is not yet connected to diary persistence or
 * platform keystores. The returned master key exists in process memory only.
 */
class VaultSession internal constructor(private val masterKey: ByteArray) {
    internal fun <T> useKey(block: (ByteArray) -> T): T = block(masterKey)
    fun destroy() = masterKey.fill(0)
}

data class VaultCreation(val envelope: ByteArray, val session: VaultSession)

class VaultManager(private val crypto: VaultCrypto = createVaultCrypto()) {
    fun create(passphrase: CharArray): VaultCreation {
        var passphraseBytes: ByteArray? = null
        var wrappingKey: ByteArray? = null
        var masterKey: ByteArray? = null
        var salt: ByteArray? = null
        var wrapped: ByteArray? = null
        try {
            passphraseBytes = passphrase.concatToString().encodeToByteArray()
            require(passphraseBytes.size >= 12) { "Passphrase must contain at least 12 UTF-8 bytes." }
            salt = crypto.randomBytes(SALT_BYTES)
            masterKey = crypto.randomBytes(KEY_BYTES)
            wrappingKey = crypto.deriveWrappingKey(requireNotNull(passphraseBytes), requireNotNull(salt))
            wrapped = crypto.encrypt(requireNotNull(wrappingKey), requireNotNull(masterKey), WRAP_AAD)
            val envelope = encodeEnvelope(requireNotNull(salt), requireNotNull(wrapped))
            val sessionKey = requireNotNull(masterKey)
            masterKey = null // Ownership transfers to the live session.
            return VaultCreation(envelope, VaultSession(sessionKey))
        } finally {
            passphraseBytes?.fill(0)
            wrappingKey?.fill(0)
            masterKey?.fill(0)
            salt?.fill(0)
            wrapped?.fill(0)
            passphrase.fill('\u0000')
        }
    }

    fun unlock(passphrase: CharArray, envelope: ByteArray): VaultSession {
        var passphraseBytes: ByteArray? = null
        var wrappingKey: ByteArray? = null
        var decoded: Pair<ByteArray, ByteArray>? = null
        var masterKey: ByteArray? = null
        try {
            decoded = decodeEnvelope(envelope)
            passphraseBytes = passphrase.concatToString().encodeToByteArray()
            require(passphraseBytes.size >= 12) { "Passphrase must contain at least 12 UTF-8 bytes." }
            val parts = requireNotNull(decoded)
            wrappingKey = crypto.deriveWrappingKey(requireNotNull(passphraseBytes), parts.first)
            masterKey = crypto.decrypt(requireNotNull(wrappingKey), parts.second, WRAP_AAD)
            require(requireNotNull(masterKey).size == KEY_BYTES) { "Invalid vault master key." }
            val sessionKey = requireNotNull(masterKey)
            masterKey = null // Ownership transfers to the live session.
            return VaultSession(sessionKey)
        } finally {
            passphraseBytes?.fill(0)
            wrappingKey?.fill(0)
            decoded?.first?.fill(0)
            decoded?.second?.fill(0)
            masterKey?.fill(0)
            passphrase.fill('\u0000')
        }
    }

    /** Re-wraps the same vault master key under a new passphrase; record ciphertext is unchanged. */
    fun changePassphrase(oldPassphrase: CharArray, newPassphrase: CharArray, envelope: ByteArray): ByteArray {
        var session: VaultSession? = null
        var newPassphraseBytes: ByteArray? = null
        var wrappingKey: ByteArray? = null
        var masterKeyCopy: ByteArray? = null
        var salt: ByteArray? = null
        var wrapped: ByteArray? = null
        try {
            session = unlock(oldPassphrase, envelope)
            newPassphraseBytes = newPassphrase.concatToString().encodeToByteArray()
            require(newPassphraseBytes.size >= 12) { "New passphrase must contain at least 12 UTF-8 bytes." }
            salt = crypto.randomBytes(SALT_BYTES)
            masterKeyCopy = session.useKey { it.copyOf() }
            wrappingKey = crypto.deriveWrappingKey(newPassphraseBytes, salt)
            wrapped = crypto.encrypt(wrappingKey, masterKeyCopy, WRAP_AAD)
            return encodeEnvelope(salt, wrapped)
        } finally {
            session?.destroy()
            newPassphrase.fill('\u0000')
            newPassphraseBytes?.fill(0)
            wrappingKey?.fill(0)
            masterKeyCopy?.fill(0)
            salt?.fill(0)
            wrapped?.fill(0)
        }
    }


    /**
     * Creates a separate 256-bit recovery credential and wraps the same vault master key
     * directly with AES-GCM. The recovery credential is shown to the user once; only its
     * encrypted wrapper is persisted. It is not derived from the vault passphrase.
     */
    fun createRecoveryCredential(session: VaultSession): Pair<String, ByteArray> {
        val recoveryKey = crypto.randomBytes(KEY_BYTES)
        var wrapped: ByteArray? = null
        try {
            wrapped = session.useKey { crypto.encrypt(recoveryKey, it, RECOVERY_AAD) }
            val envelope = RECOVERY_MAGIC + byteArrayOf(VERSION.toByte()) + requireNotNull(wrapped).copyOf()
            return hex(recoveryKey) to envelope
        } catch (error: Throwable) {
            recoveryKey.fill(0)
            throw error
        } finally {
            wrapped?.fill(0)
        }
    }

    /** Opens the recovery wrapper after strict credential and envelope validation. */
    fun unlockWithRecoveryCredential(recoveryCredential: CharArray, envelope: ByteArray): VaultSession {
        var recoveryKey: ByteArray? = null
        var masterKey: ByteArray? = null
        try {
            recoveryKey = parseRecoveryCredential(recoveryCredential)
            require(envelope.size == RECOVERY_MAGIC.size + 1 + 12 + KEY_BYTES + 16) {
                "Recovery envelope is malformed."
            }
            require(envelope.copyOfRange(0, RECOVERY_MAGIC.size).contentEquals(RECOVERY_MAGIC)) {
                "This is not a LIFELOG recovery envelope."
            }
            require(envelope[RECOVERY_MAGIC.size].toInt() == VERSION) { "Unsupported recovery envelope version." }
            val wrapped = envelope.copyOfRange(RECOVERY_MAGIC.size + 1, envelope.size)
            try {
                masterKey = crypto.decrypt(recoveryKey, wrapped, RECOVERY_AAD)
            } finally {
                wrapped.fill(0)
            }
            require(requireNotNull(masterKey).size == KEY_BYTES) { "Recovery credential did not unlock a valid vault key." }
            val sessionKey = requireNotNull(masterKey)
            masterKey = null
            return VaultSession(sessionKey)
        } finally {
            recoveryCredential.fill('\\u0000')
            recoveryKey?.fill(0)
            masterKey?.fill(0)
        }
    }

    private fun parseRecoveryCredential(value: CharArray): ByteArray {
        require(value.size == KEY_BYTES * 2 && value.all { it in "0123456789abcdefABCDEF" }) {
            "Recovery key must be exactly 64 hexadecimal characters."
        }
        return ByteArray(KEY_BYTES) { index ->
            val high = value[index * 2].digitToInt(16)
            val low = value[index * 2 + 1].digitToInt(16)
            ((high shl 4) or low).toByte()
        }
    }

    private fun hex(bytes: ByteArray): String {
        val digits = "0123456789abcdef"
        return buildString(bytes.size * 2) {
            bytes.forEach { byte ->
                val value = byte.toInt() and 0xff
                append(digits[value ushr 4])
                append(digits[value and 0x0f])
            }
        }
    }

    private fun encodeEnvelope(salt: ByteArray, wrapped: ByteArray): ByteArray {
        require(salt.size == SALT_BYTES)
        require(wrapped.size == 12 + KEY_BYTES + 16)
        return MAGIC + byteArrayOf(VERSION.toByte()) + salt + wrapped
    }

    private fun decodeEnvelope(envelope: ByteArray): Pair<ByteArray, ByteArray> {
        require(envelope.size == MAGIC.size + 1 + SALT_BYTES + 12 + KEY_BYTES + 16) {
            "Invalid vault envelope length."
        }
        val header = envelope.copyOfRange(0, MAGIC.size)
        try {
            require(header.contentEquals(MAGIC)) { "Not a LIFELOG vault envelope." }
        } finally {
            header.fill(0)
        }
        require(envelope[MAGIC.size].toInt() == VERSION) { "Unsupported vault version." }
        val saltStart = MAGIC.size + 1
        val wrappedStart = saltStart + SALT_BYTES
        return envelope.copyOfRange(saltStart, wrappedStart) to envelope.copyOfRange(wrappedStart, envelope.size)
    }

    private companion object {
        val MAGIC = byteArrayOf(0x4c, 0x49, 0x46, 0x45, 0x56, 0x4c, 0x54)
        val RECOVERY_MAGIC = "LIFERKY1".encodeToByteArray()
        val RECOVERY_AAD = "LIFELOG|VMK|RECOVERY|v1".encodeToByteArray()
        const val VERSION = 1
        const val SALT_BYTES = 16
        const val KEY_BYTES = 32
        val WRAP_AAD = "LIFELOG|VMK|v1".encodeToByteArray()
    }
}
