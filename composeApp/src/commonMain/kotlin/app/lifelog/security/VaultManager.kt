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
        const val VERSION = 1
        const val SALT_BYTES = 16
        const val KEY_BYTES = 32
        val WRAP_AAD = "LIFELOG|VMK|v1".encodeToByteArray()
    }
}
