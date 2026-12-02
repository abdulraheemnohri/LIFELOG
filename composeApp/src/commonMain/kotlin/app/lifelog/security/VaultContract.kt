package app.lifelog.security

/**
 * Platform-backed cryptographic primitives. Implementations must use a CSPRNG,
 * Argon2id and AES-256-GCM. Callers are responsible for clearing secret arrays.
 */
interface VaultCrypto {
    fun randomBytes(size: Int): ByteArray
    fun deriveWrappingKey(passphrase: ByteArray, salt: ByteArray): ByteArray
    fun encrypt(key: ByteArray, plaintext: ByteArray, associatedData: ByteArray): ByteArray
    fun decrypt(key: ByteArray, nonceAndCiphertext: ByteArray, associatedData: ByteArray): ByteArray
}

/** Platform implementations are supplied by Android and desktop source sets. */
expect fun createVaultCrypto(): VaultCrypto
