package app.lifelog.security

import app.lifelog.data.DiaryRepository

/**
 * Persists only the passphrase-wrapped vault envelope. The envelope contains no plaintext
 * diary data and cannot reveal the random vault master key without the user's passphrase.
 *
 * This adapter stores the envelope in the existing local settings table. Platform-backed
 * keystore protection and repository encryption are separate integration steps.
 */
interface VaultMetadataStore {
    suspend fun loadEnvelope(): ByteArray?
    suspend fun saveEnvelope(envelope: ByteArray)
    suspend fun clearEnvelope()
    suspend fun loadRecoveryEnvelope(): ByteArray?
    suspend fun saveRecoveryEnvelope(envelope: ByteArray)
    suspend fun clearRecoveryEnvelope()
}

class SettingsVaultMetadataStore(
    private val repository: DiaryRepository
) : VaultMetadataStore {
    override suspend fun loadEnvelope(): ByteArray? {
        val encoded = repository.readSettings()[SETTING_KEY]
            ?.takeIf { it.isNotEmpty() } ?: return null
        return decodeHex(encoded)
    }

    override suspend fun saveEnvelope(envelope: ByteArray) {
        require(envelope.isNotEmpty() && envelope.size <= MAX_ENVELOPE_BYTES) {
            "Vault envelope size is invalid."
        }
        repository.writeSetting(SETTING_KEY, encodeHex(envelope))
    }

    override suspend fun clearEnvelope() {
        // The repository contract intentionally exposes no arbitrary setting deletion.
        repository.writeSetting(SETTING_KEY, "")
    }


    override suspend fun loadRecoveryEnvelope(): ByteArray? {
        val encoded = repository.readSettings()[RECOVERY_SETTING_KEY]
            ?.takeIf { it.isNotEmpty() } ?: return null
        return decodeHex(encoded)
    }

    override suspend fun saveRecoveryEnvelope(envelope: ByteArray) {
        require(envelope.isNotEmpty() && envelope.size <= MAX_ENVELOPE_BYTES) {
            "Recovery envelope size is invalid."
        }
        repository.writeSetting(RECOVERY_SETTING_KEY, encodeHex(envelope))
    }

    override suspend fun clearRecoveryEnvelope() {
        repository.writeSetting(RECOVERY_SETTING_KEY, "")
    }

    private fun encodeHex(bytes: ByteArray): String {
        val digits = "0123456789abcdef"
        return buildString(bytes.size * 2) {
            bytes.forEach { byte ->
                val value = byte.toInt() and 0xff
                append(digits[value ushr 4])
                append(digits[value and 0x0f])
            }
        }
    }

    private fun decodeHex(value: String): ByteArray {
        require(value.length % 2 == 0 && value.length <= MAX_ENVELOPE_BYTES * 2) {
            "Stored vault envelope is malformed."
        }
        return ByteArray(value.length / 2) { index ->
            val high = value[index * 2].digitToIntOrNull(16)
                ?: throw IllegalArgumentException("Stored vault envelope contains invalid data.")
            val low = value[index * 2 + 1].digitToIntOrNull(16)
                ?: throw IllegalArgumentException("Stored vault envelope contains invalid data.")
            ((high shl 4) or low).toByte()
        }
    }

    private companion object {
        const val SETTING_KEY = "security.vault.envelope.v1"
        const val RECOVERY_SETTING_KEY = "security.vault.recovery.envelope.v1"
        const val MAX_ENVELOPE_BYTES = 4096
    }
}
