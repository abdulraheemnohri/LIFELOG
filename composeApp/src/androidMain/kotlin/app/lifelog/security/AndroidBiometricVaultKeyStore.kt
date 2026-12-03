package app.lifelog.security

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Optional Android biometric wrapper for the LIFELOG vault master key.
 *
 * The existing passphrase envelope remains the recovery source. This class stores only
 * an AES-GCM ciphertext in app-private preferences; the wrapping key is non-exportable
 * and requires a strong biometric for every cryptographic operation.
 */
class AndroidBiometricVaultKeyStore(
    private val activity: FragmentActivity
) {
    private val preferences = activity.getSharedPreferences(PREFERENCES, FragmentActivity.MODE_PRIVATE)
    private val executor = ContextCompat.getMainExecutor(activity)

    fun isAvailable(): Boolean =
        BiometricManager.from(activity).canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG) ==
            BiometricManager.BIOMETRIC_SUCCESS

    fun isEnrolled(): Boolean =
        preferences.contains(ENCRYPTED_KEY) && preferences.contains(NONCE)

    /**
     * Enrols the current unlocked vault key. The caller must pass a temporary key copy;
     * it is cleared on success, cancellation, and authentication error.
     */
    fun enroll(masterKey: ByteArray, onResult: (Boolean, String?) -> Unit) {
        if (masterKey.size != MASTER_KEY_BYTES) {
            masterKey.fill(0)
            onResult(false, "Invalid vault key.")
            return
        }
        if (!isAvailable()) {
            masterKey.fill(0)
            onResult(false, "A strong biometric is not enrolled or available on this device.")
            return
        }
        try {
            val cipher = Cipher.getInstance(TRANSFORMATION).apply {
                init(Cipher.ENCRYPT_MODE, getOrCreateWrappingKey())
            }
            authenticate(cipher, "Enable biometric unlock", "Confirm your biometric to protect this vault key") { authenticatedCipher, error ->
                if (authenticatedCipher == null) {
                    masterKey.fill(0)
                    onResult(false, error ?: "Biometric enrollment was cancelled.")
                    return@authenticate
                }
                try {
                    val encrypted = authenticatedCipher.doFinal(masterKey)
                    val nonce = authenticatedCipher.iv
                    try {
                        check(nonce.size == NONCE_BYTES) { "Unexpected biometric vault nonce." }
                        val persisted = preferences.edit()
                            .putString(NONCE, Base64.encodeToString(nonce, Base64.NO_WRAP))
                            .putString(ENCRYPTED_KEY, Base64.encodeToString(encrypted, Base64.NO_WRAP))
                            .commit()
                        check(persisted) { "Could not persist biometric vault protection." }
                        onResult(true, null)
                    } finally {
                        encrypted.fill(0)
                        nonce.fill(0)
                    }
                } catch (failure: Exception) {
                    clear()
                    onResult(false, failure.message ?: "Could not protect the vault key.")
                } finally {
                    masterKey.fill(0)
                }
            }
        } catch (failure: Exception) {
            masterKey.fill(0)
            clear()
            onResult(false, failure.message ?: "Biometric key setup failed.")
        }
    }

    /** Releases a temporary master-key copy only after BiometricPrompt authenticates. */
    fun unlock(onResult: (ByteArray?, String?) -> Unit) {
        if (!isEnrolled()) {
            onResult(null, "Biometric unlock is not configured. Use your vault passphrase.")
            return
        }
        if (!isAvailable()) {
            onResult(null, "Strong biometric authentication is unavailable. Use your vault passphrase.")
            return
        }
        try {
            val nonce = Base64.decode(requireNotNull(preferences.getString(NONCE, null)), Base64.NO_WRAP)
            val encrypted = Base64.decode(requireNotNull(preferences.getString(ENCRYPTED_KEY, null)), Base64.NO_WRAP)
            require(nonce.size == NONCE_BYTES && encrypted.size == MASTER_KEY_BYTES + GCM_TAG_BYTES) {
                "Stored biometric vault key is malformed."
            }
            val cipher = Cipher.getInstance(TRANSFORMATION).apply {
                init(Cipher.DECRYPT_MODE, getWrappingKey(), GCMParameterSpec(GCM_TAG_BITS, nonce))
            }
            authenticate(cipher, "Unlock LIFELOG", "Authenticate to unlock your private diary") { authenticatedCipher, error ->
                if (authenticatedCipher == null) {
                    nonce.fill(0)
                    encrypted.fill(0)
                    onResult(null, error ?: "Biometric unlock was cancelled.")
                    return@authenticate
                }
                try {
                    val masterKey = authenticatedCipher.doFinal(encrypted)
                    if (masterKey.size != MASTER_KEY_BYTES) {
                        masterKey.fill(0)
                        error("Biometric vault key has an invalid length.")
                    }
                    onResult(masterKey, null)
                } catch (failure: Exception) {
                    clear()
                    onResult(null, "Biometric key is unavailable or invalidated. Unlock with your passphrase and enable biometrics again.")
                } finally {
                    nonce.fill(0)
                    encrypted.fill(0)
                }
            }
        } catch (failure: Exception) {
            clear()
            onResult(null, "Biometric key is unavailable or invalidated. Unlock with your passphrase and enable biometrics again.")
        }
    }

    /** Removes the biometric wrapper; the passphrase-protected vault is not changed. */
    fun clear() {
        preferences.edit().remove(NONCE).remove(ENCRYPTED_KEY).apply()
        runCatching {
            val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
            keyStore.deleteEntry(KEY_ALIAS)
        }
    }

    private fun authenticate(
        cipher: Cipher,
        title: String,
        subtitle: String,
        callback: (Cipher?, String?) -> Unit
    ) {
        val prompt = BiometricPrompt(
            activity,
            executor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    callback(result.cryptoObject?.cipher, null)
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    callback(null, errString.toString())
                }
            }
        )
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle(title)
            .setSubtitle(subtitle)
            .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG)
            .setNegativeButtonText("Use passphrase")
            .build()
        prompt.authenticate(info, BiometricPrompt.CryptoObject(cipher))
    }

    private fun getOrCreateWrappingKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        (keyStore.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        generator.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .setUserAuthenticationRequired(true)
                .setUserAuthenticationValidityDurationSeconds(-1)
                .setInvalidatedByBiometricEnrollment(true)
                .build()
        )
        return generator.generateKey()
    }

    private fun getWrappingKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        return keyStore.getKey(KEY_ALIAS, null) as? SecretKey
            ?: throw IllegalStateException("Biometric wrapping key is missing.")
    }

    private companion object {
        const val PREFERENCES = "lifelog_biometric_vault"
        const val ANDROID_KEYSTORE = "AndroidKeyStore"
        const val KEY_ALIAS = "lifelog.vault.biometric.wrap.v1"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val NONCE = "nonce"
        const val ENCRYPTED_KEY = "encrypted_master_key"
        const val MASTER_KEY_BYTES = 32
        const val NONCE_BYTES = 12
        const val GCM_TAG_BITS = 128
        const val GCM_TAG_BYTES = 16
    }
}
