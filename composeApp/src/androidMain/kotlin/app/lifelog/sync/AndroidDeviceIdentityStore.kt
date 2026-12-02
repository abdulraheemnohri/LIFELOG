package app.lifelog.sync

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import org.bouncycastle.jce.provider.BouncyCastleProvider
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.Security
import java.security.Signature
import java.security.spec.PKCS8EncodedKeySpec
import java.security.spec.X509EncodedKeySpec
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Stable Android Ed25519 installation identity.
 *
 * The private key is encrypted at rest with an AES-GCM key held by Android Keystore.
 * This identity is not a pairing credential by itself: peers must still verify a
 * signed handshake, compare fingerprints, and explicitly approve one another.
 */
class AndroidDeviceIdentityStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    data class Identity(
        val deviceId: String,
        val publicKeyX509: ByteArray,
        val fingerprintSha256: String
    )

    @Synchronized
    fun getIdentity(): Identity = synchronized(lock) {
        val pair = loadOrCreateKeyPair()
        val pub = pair.public.encoded
        Identity(deviceId(pub), pub.copyOf(), fingerprint(pub))
    }

    /** Sign exact handshake transcript bytes; callers must include protocol and both nonces. */
    @Synchronized
    fun sign(transcript: ByteArray): ByteArray = synchronized(lock) {
        require(transcript.isNotEmpty() && transcript.size <= MAX_TRANSCRIPT_BYTES) {
            "Invalid identity-signature transcript size."
        }
        val pair = loadOrCreateKeyPair()
        signature().run {
            initSign(pair.private)
            update(transcript)
            sign()
        }
    }

    /** Verify a peer signature only after bounding and validating its encoded public key. */
    fun verify(publicKeyX509: ByteArray, transcript: ByteArray, signatureBytes: ByteArray): Boolean {
        if (publicKeyX509.isEmpty() || publicKeyX509.size > MAX_PUBLIC_KEY_BYTES) return false
        if (transcript.isEmpty() || transcript.size > MAX_TRANSCRIPT_BYTES) return false
        if (signatureBytes.size != ED25519_SIGNATURE_BYTES) return false
        return try {
            val key = keyFactory().generatePublic(X509EncodedKeySpec(publicKeyX509))
            signature().run {
                initVerify(key)
                update(transcript)
                verify(signatureBytes)
            }
        } catch (_: Exception) {
            false
        }
    }

    private fun loadOrCreateKeyPair(): java.security.KeyPair {
        val stored = prefs.getString(DATA_KEY, null)
        if (stored != null) {
            val plaintext = decrypt(Base64.decode(stored, Base64.NO_WRAP))
            try {
                DataInputStream(ByteArrayInputStream(plaintext)).use { input ->
                    require(input.readInt() == FORMAT_VERSION) { "Unsupported identity version." }
                    val publicBytes = input.readBounded(MAX_PUBLIC_KEY_BYTES)
                    val privateBytes = input.readBounded(MAX_PRIVATE_KEY_BYTES)
                    require(input.read() == -1) { "Unexpected trailing identity data." }
                    try {
                        val pub = keyFactory().generatePublic(X509EncodedKeySpec(publicBytes))
                        val priv = keyFactory().generatePrivate(PKCS8EncodedKeySpec(privateBytes))
                        require(pub.algorithm.equals("Ed25519", true) && priv.algorithm.equals("Ed25519", true)) {
                            "Invalid stored identity key algorithm."
                        }
                        return java.security.KeyPair(pub, priv)
                    } finally {
                        publicBytes.fill(0)
                        privateBytes.fill(0)
                    }
                }
            } finally {
                plaintext.fill(0)
            }
        }

        val generated = keyPairGenerator().generateKeyPair()
        val publicBytes = generated.public.encoded
        val privateBytes = generated.private.encoded
        val plaintext = ByteArrayOutputStream().use { bytes ->
            DataOutputStream(bytes).use { out ->
                out.writeInt(FORMAT_VERSION)
                out.writeBounded(publicBytes)
                out.writeBounded(privateBytes)
            }
            bytes.toByteArray()
        }
        try {
            val envelope = encrypt(plaintext)
            check(prefs.edit().putString(DATA_KEY, Base64.encodeToString(envelope, Base64.NO_WRAP)).commit()) {
                "Could not persist device identity."
            }
            envelope.fill(0)
        } finally {
            plaintext.fill(0)
            privateBytes.fill(0)
        }
        return generated
    }

    private fun encrypt(plain: ByteArray): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateWrappingKey())
        cipher.updateAAD(AAD)
        val nonce = cipher.iv
        val encrypted = cipher.doFinal(plain)
        return ByteArrayOutputStream().use { bytes ->
            DataOutputStream(bytes).use { out ->
                out.writeInt(FORMAT_VERSION)
                out.writeInt(nonce.size); out.write(nonce)
                out.writeInt(encrypted.size); out.write(encrypted)
            }
            bytes.toByteArray()
        }.also { encrypted.fill(0) }
    }

    private fun decrypt(envelope: ByteArray): ByteArray {
        DataInputStream(ByteArrayInputStream(envelope)).use { input ->
            require(input.readInt() == FORMAT_VERSION) { "Unsupported identity envelope." }
            val nonceSize = input.readInt()
            require(nonceSize == 12) { "Invalid identity nonce." }
            val nonce = ByteArray(nonceSize).also(input::readFully)
            val size = input.readInt()
            require(size in 16..MAX_ENVELOPE_BYTES) { "Invalid identity ciphertext length." }
            val ciphertext = ByteArray(size).also(input::readFully)
            require(input.read() == -1) { "Unexpected trailing identity envelope." }
            try {
                return Cipher.getInstance("AES/GCM/NoPadding").run {
                    init(Cipher.DECRYPT_MODE, getOrCreateWrappingKey(), GCMParameterSpec(128, nonce))
                    updateAAD(AAD)
                    doFinal(ciphertext)
                }
            } finally {
                nonce.fill(0)
                ciphertext.fill(0)
            }
        }
    }

    private fun getOrCreateWrappingKey(): SecretKey {
        val store = java.security.KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .setRandomizedEncryptionRequired(true)
                .build()
        )
        return generator.generateKey()
    }

    private fun fingerprint(encodedPublicKey: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(encodedPublicKey).joinToString("") {
            "%02X".format(it)
        }

    private fun deviceId(encodedPublicKey: ByteArray): String =
        Base64.encodeToString(MessageDigest.getInstance("SHA-256").digest(encodedPublicKey).copyOfRange(0, 18), Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)

    private fun ensureProvider() {
        if (Security.getProvider(PROVIDER) == null) Security.addProvider(BouncyCastleProvider())
    }
    private fun keyPairGenerator(): KeyPairGenerator {
        ensureProvider()
        return KeyPairGenerator.getInstance("Ed25519", PROVIDER)
    }
    private fun keyFactory(): KeyFactory {
        ensureProvider()
        return KeyFactory.getInstance("Ed25519", PROVIDER)
    }
    private fun signature(): Signature {
        ensureProvider()
        return Signature.getInstance("Ed25519", PROVIDER)
    }

    private fun DataOutputStream.writeBounded(bytes: ByteArray) {
        require(bytes.isNotEmpty() && bytes.size <= MAX_PRIVATE_KEY_BYTES)
        writeInt(bytes.size); write(bytes)
    }
    private fun DataInputStream.readBounded(max: Int): ByteArray {
        val size = readInt()
        require(size in 1..max)
        return ByteArray(size).also(::readFully)
    }

    private companion object {
        const val PREFS = "lifelog_device_identity"
        const val DATA_KEY = "identity_envelope_v1"
        const val KEY_ALIAS = "lifelog.device.identity.wrap.v1"
        const val FORMAT_VERSION = 1
        const val PROVIDER = "BC"
        const val ED25519_SIGNATURE_BYTES = 64
        const val MAX_PUBLIC_KEY_BYTES = 256
        const val MAX_PRIVATE_KEY_BYTES = 256
        const val MAX_ENVELOPE_BYTES = 1024
        const val MAX_TRANSCRIPT_BYTES = 64 * 1024
        val AAD = "LIFELOG-DEVICE-IDENTITY-V1".toByteArray(Charsets.US_ASCII)
        val lock = Any()
    }
}
