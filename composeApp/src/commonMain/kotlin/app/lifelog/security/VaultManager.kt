package app.lifelog.security

/**
 * Versioned passphrase-wrapped random vault master key.
 *
 * The returned master key exists in process memory only. The caller must persist the
 * envelope in protected local storage and clear the session key when the vault locks.
 */
class VaultSession internal constructor(
    val masterKey: ByteArray
) {
    fun destroy() = masterKey.fill(0)
}

data class VaultCreation(val envelope: ByteArray, val session: VaultSession)

class VaultManager(private val crypto: VaultCrypto = createVaultCrypto()) {
    fun create(passphrase: CharArray): VaultCreation {
        val passphraseBytes = passphrase.concatToString().encodeToByteArray()
        val salt = crypto.randomBytes(SALT_BYTES)
        val masterKey = crypto.randomBytes(KEY_BYTES)
        val wrappingKey = crypto.deriveWrappingKey(passphraseBytes, salt)
        return try {
            val wrapped = crypto.encrypt(wrappingKey, masterKey, WRAP_AAD)
            VaultCreation(encodeEnvelope(salt, wrapped), VaultSession(masterKey))
        } catch (error: Throwable) {
            masterKey.fill(0)
            throw error
        } finally {
            passphraseBytes.fill(0)
            wrappingKey.fill(0)
            passphrase.fill('\u0000')
        }
    }

    fun unlock(passphrase: CharArray, envelope: ByteArray): VaultSession {
        val decoded = decodeEnvelope(envelope)
        val passphraseBytes = passphrase.concatToString().encodeToByteArray()
        val wrappingKey = crypto.deriveWrappingKey(passphraseBytes, decoded.first)
        return try {
            val masterKey = crypto.decrypt(wrappingKey, decoded.second, WRAP_AAD)
            require(masterKey.size == KEY_BYTES) { "Invalid vault master key." }
            VaultSession(masterKey)
        } finally {
            passphraseBytes.fill(0)
            wrappingKey.fill(0)
            passphrase.fill('\u0000')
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
        require(envelope.copyOfRange(0, MAGIC.size).contentEquals(MAGIC)) {
            "Not a LIFELOG vault envelope."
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
