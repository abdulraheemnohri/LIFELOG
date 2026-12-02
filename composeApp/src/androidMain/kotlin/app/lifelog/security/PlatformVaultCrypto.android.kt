package app.lifelog.security

import org.bouncycastle.crypto.generators.Argon2BytesGenerator
import org.bouncycastle.crypto.params.Argon2Parameters
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

actual fun createVaultCrypto(): VaultCrypto = JvmVaultCrypto()

/** Android/JVM crypto adapter. AES-GCM is provided by Android's JCA provider. */
private class JvmVaultCrypto : VaultCrypto {
    private val random = SecureRandom()

    override fun randomBytes(size: Int): ByteArray {
        require(size in 1..1_048_576)
        return ByteArray(size).also(random::nextBytes)
    }

    override fun deriveWrappingKey(passphrase: ByteArray, salt: ByteArray): ByteArray {
        require(passphrase.size >= 12) { "Passphrase must contain at least 12 UTF-8 bytes." }
        require(salt.size == 16) { "Argon2id salt must be 16 bytes." }
        val parameters = Argon2Parameters.Builder(Argon2Parameters.ARGON2_id)
            .withVersion(Argon2Parameters.ARGON2_VERSION_13)
            .withIterations(3)
            .withMemoryAsKB(65_536)
            .withParallelism(1)
            .withSalt(salt)
            .build()
        return ByteArray(32).also { output ->
            Argon2BytesGenerator().apply { init(parameters) }.generateBytes(passphrase, output)
        }
    }

    override fun encrypt(key: ByteArray, plaintext: ByteArray, associatedData: ByteArray): ByteArray {
        require(key.size == 32) { "AES-256 key must be 32 bytes." }
        val nonce = randomBytes(12)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, nonce))
        cipher.updateAAD(associatedData)
        return nonce + cipher.doFinal(plaintext)
    }

    override fun decrypt(key: ByteArray, nonceAndCiphertext: ByteArray, associatedData: ByteArray): ByteArray {
        require(key.size == 32) { "AES-256 key must be 32 bytes." }
        require(nonceAndCiphertext.size >= 12 + 16) { "Encrypted payload is truncated." }
        val nonce = nonceAndCiphertext.copyOfRange(0, 12)
        val ciphertext = nonceAndCiphertext.copyOfRange(12, nonceAndCiphertext.size)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, nonce))
        cipher.updateAAD(associatedData)
        return cipher.doFinal(ciphertext)
    }
}
