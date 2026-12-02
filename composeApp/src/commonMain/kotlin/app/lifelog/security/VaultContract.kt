package app.lifelog.security

/**
 * Platform implementations are intentionally not stubbed with fake cryptography.
 * Wire maintained AES-GCM and Argon2id libraries before enabling vault creation.
 */
interface VaultCrypto {
    fun encrypt(plaintext: ByteArray, associatedData: ByteArray): ByteArray
    fun decrypt(ciphertext: ByteArray, associatedData: ByteArray): ByteArray
}
