package app.lifelog.security

/**
 * Read-only summary of a vault payload audit.
 *
 * Plaintext and invalid ciphertext are reported separately so a successful unlock cannot
 * be mistaken for proof that every persisted row was migrated and authenticated.
 */
data class VaultIntegrityReport(
    val validEncryptedEntries: Int,
    val plaintextEntries: Int,
    val invalidEncryptedEntries: Int,
    val validEncryptedFeatureRecords: Int,
    val plaintextFeatureRecords: Int,
    val invalidEncryptedFeatureRecords: Int
) {
    val totalEntries: Int get() = validEncryptedEntries + plaintextEntries + invalidEncryptedEntries
    val totalFeatureRecords: Int
        get() = validEncryptedFeatureRecords + plaintextFeatureRecords + invalidEncryptedFeatureRecords

    val isComplete: Boolean
        get() = plaintextEntries == 0 &&
            invalidEncryptedEntries == 0 &&
            plaintextFeatureRecords == 0 &&
            invalidEncryptedFeatureRecords == 0
}
