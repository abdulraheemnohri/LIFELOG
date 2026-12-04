package app.lifelog.security

import app.lifelog.data.ManagedDiaryRepository
import app.lifelog.domain.DiaryEntry
import app.lifelog.domain.FeatureRecord
import app.lifelog.domain.LifelogFeature
import app.lifelog.domain.Mood

/**
 * Transparent encryption boundary for the local repository.
 *
 * Only stable row identity and timestamp columns remain queryable. Diary content, mood,
 * tags, favorites and feature-record fields are sealed with AES-GCM before reaching storage.
 * Existing plaintext rows are migrated incrementally after a vault is unlocked; each row is
 * idempotently recognizable, so an interrupted migration can safely resume.
 */
class VaultEncryptedDiaryRepository(
    private val delegate: ManagedDiaryRepository,
    nowMillis: () -> Long
) : ManagedDiaryRepository {
    private val controller = VaultController(nowMillis = nowMillis)
    private val metadata = SettingsVaultMetadataStore(delegate)

    override val storageEngine: String get() = delegate.storageEngine + " · encrypted vault"
    val isVaultConfigured: Boolean get() = envelopePresent
    val isUnlocked: Boolean get() = controller.state == VaultState.UNLOCKED
    private var envelopePresent = false
    var hasRecoveryCredential: Boolean = false
        private set

    override suspend fun initialize() {
        delegate.initialize()
        envelopePresent = metadata.loadEnvelope()?.also { it.fill(0) } != null
        hasRecoveryCredential = metadata.loadRecoveryEnvelope()?.also { it.fill(0) } != null
    }

    suspend fun createVault(passphrase: CharArray) {
        check(!envelopePresent) { "A vault is already configured. Unlock it instead." }
        val envelope = controller.create(passphrase)
        try {
            metadata.saveEnvelope(envelope)
            envelopePresent = true
            migratePlaintextRows()
        } catch (error: Throwable) {
            controller.lock()
            throw error
        } finally {
            envelope.fill(0)
        }
    }

    suspend fun unlockVault(passphrase: CharArray) {
        val envelope = metadata.loadEnvelope()
            ?: throw IllegalStateException("No vault is configured. Create a vault first.")
        try {
            controller.unlock(passphrase, envelope)
            migratePlaintextRows()
        } catch (error: Throwable) {
            controller.lock()
            throw error
        } finally {
            envelope.fill(0)
        }
    }

    /**
     * Unlocks using a master key released by a platform authenticator (for example,
     * Android BiometricPrompt + an authentication-bound Android Keystore key).
     * The supplied array is always cleared; the controller keeps its own session copy.
     */

    /**
     * Creates an independent recovery credential. The returned 64-character key must be
     * shown once and stored somewhere outside this device.
     */
    suspend fun createRecoveryCredential(): String {
        requireUnlocked()
        val (credential, envelope) = controller.createRecoveryCredential()
        try {
            metadata.saveRecoveryEnvelope(envelope)
            hasRecoveryCredential = true
            return credential
        } finally {
            envelope.fill(0)
        }
    }

    /** Unlocks and resumes any interrupted migration using the user-held recovery key. */
    suspend fun unlockWithRecoveryCredential(recoveryCredential: CharArray) {
        val envelope = metadata.loadRecoveryEnvelope()
            ?: throw IllegalStateException("No recovery key is configured for this vault.")
        try {
            controller.unlockWithRecoveryCredential(recoveryCredential, envelope)
            migratePlaintextRows()
        } catch (error: Throwable) {
            controller.lock()
            throw error
        } finally {
            envelope.fill(0)
            recoveryCredential.fill('\u0000')
        }
    }

    /** Revokes only the local recovery wrapper; the vault passphrase remains valid. */
    suspend fun removeRecoveryCredential() {
        requireUnlocked()
        metadata.clearRecoveryEnvelope()
        hasRecoveryCredential = false
    }

    internal suspend fun unlockWithPlatformMasterKey(masterKey: ByteArray) {
        try {
            controller.unlockWithMasterKey(masterKey)
            migratePlaintextRows()
        } catch (error: Throwable) {
            controller.lock()
            throw error
        } finally {
            masterKey.fill(0)
        }
    }

    /** Changes the passphrase without re-encrypting diary records or replacing the active session. */
    suspend fun changePassphrase(currentPassphrase: CharArray, newPassphrase: CharArray) {
        val envelope = metadata.loadEnvelope()
            ?: throw IllegalStateException("No vault is configured.")
        try {
            val replacement = VaultManager().changePassphrase(currentPassphrase, newPassphrase, envelope)
            try {
                metadata.saveEnvelope(replacement)
            } finally {
                replacement.fill(0)
            }
        } finally {
            envelope.fill(0)
        }
    }

    /** Temporary copy used only to enrol the Android Keystore biometric wrapper. */
    internal fun copyMasterKeyForBiometricEnrollment(): ByteArray {
        check(controller.state == VaultState.UNLOCKED) { "Unlock the vault before enabling biometrics." }
        return controller.copyMasterKeyForPlatform()
    }

    fun lockVault() = controller.lock()

    /** Configure the local vault auto-lock timeout (1–60 minutes). */
    fun setAutoLockTimeoutMinutes(minutes: Int) {
        require(minutes in 1..60) { "Auto-lock timeout must be between 1 and 60 minutes." }
        controller.setIdleTimeoutMillis(minutes * 60_000L)
    }

    /** Refresh the inactivity deadline after trusted foreground user interaction. */
    fun touchVault() {
        check(controller.state == VaultState.UNLOCKED) { "Vault is locked." }
        controller.touch()
    }

    override suspend fun listEntries(): List<DiaryEntry> {
        if (!envelopePresent) return delegate.listEntries()
        requireUnlocked()
        return delegate.listEntries().map(::decryptEntry)
    }

    override suspend fun saveEntry(entry: DiaryEntry) {
        if (!envelopePresent) {
            delegate.saveEntry(entry)
            return
        }
        requireUnlocked()
        delegate.saveEntry(encryptEntry(entry))
    }

    override suspend fun deleteEntry(id: String) {
        if (!envelopePresent) {
            delegate.deleteEntry(id)
            return
        }
        requireUnlocked()
        delegate.deleteEntry(id)
    }

    override suspend fun listFeatureRecords(feature: LifelogFeature?): List<FeatureRecord> {
        if (!envelopePresent) return delegate.listFeatureRecords(feature)
        requireUnlocked()
        val records = delegate.listFeatureRecords(null).map(::decryptFeatureRecord)
        return if (feature == null) records else records.filter { it.feature == feature }
    }

    override suspend fun saveFeatureRecord(record: FeatureRecord) {
        if (!envelopePresent) {
            delegate.saveFeatureRecord(record)
            return
        }
        requireUnlocked()
        delegate.saveFeatureRecord(encryptFeatureRecord(record))
    }

    override suspend fun deleteFeatureRecord(id: String) {
        if (!envelopePresent) {
            delegate.deleteFeatureRecord(id)
            return
        }
        requireUnlocked()
        delegate.deleteFeatureRecord(id)
    }

    // Settings are limited to non-diary preferences and the passphrase-wrapped VMK envelope.
    override suspend fun readSettings(): Map<String, String> = delegate.readSettings()
    override suspend fun writeSetting(key: String, value: String) = delegate.writeSetting(key, value)

    override fun close() {
        controller.lock()
        delegate.close()
    }

    /**
     * Performs a read-only integrity audit of every persisted diary/workspace payload.
     * It detects plaintext rows left by interrupted or out-of-band writes and ciphertext
     * that cannot be authenticated/decrypted. It never rewrites or deletes user data.
     */
    suspend fun verifyVaultIntegrity(): VaultIntegrityReport {
        requireUnlocked()
        val entries = delegate.listEntries()
        val features = delegate.listFeatureRecords()
        var validEntries = 0
        var plaintextEntries = 0
        var invalidEntries = 0
        var validFeatures = 0
        var plaintextFeatures = 0
        var invalidFeatures = 0

        entries.forEach { row ->
            if (!isEncryptedEntry(row)) {
                plaintextEntries++
            } else {
                try {
                    decryptEntry(row)
                    validEntries++
                } catch (_: Exception) {
                    invalidEntries++
                }
            }
        }
        features.forEach { row ->
            if (!isEncryptedFeature(row)) {
                plaintextFeatures++
            } else {
                try {
                    decryptFeatureRecord(row)
                    validFeatures++
                } catch (_: Exception) {
                    invalidFeatures++
                }
            }
        }
        return VaultIntegrityReport(
            validEncryptedEntries = validEntries,
            plaintextEntries = plaintextEntries,
            invalidEncryptedEntries = invalidEntries,
            validEncryptedFeatureRecords = validFeatures,
            plaintextFeatureRecords = plaintextFeatures,
            invalidEncryptedFeatureRecords = invalidFeatures
        )
    }

    private suspend fun migratePlaintextRows() {
        // Save operations are upserts. Rows already marked as encrypted are skipped.
        delegate.listEntries().forEach { row ->
            if (!isEncryptedEntry(row)) delegate.saveEntry(encryptEntry(row))
        }
        delegate.listFeatureRecords().forEach { row ->
            if (!isEncryptedFeature(row)) delegate.saveFeatureRecord(encryptFeatureRecord(row))
        }
    }

    private fun encryptEntry(entry: DiaryEntry): DiaryEntry {
        if (isEncryptedEntry(entry)) return entry
        val payload = pack(
            listOf(entry.title, entry.body, entry.mood?.name ?: "", entry.isFavorite.toString()) + 
                listOf(entry.tags.size.toString()) + entry.tags
        )
        val sealed = controller.encryptRecord("diary_entry", entry.id, 1, payload)
        payload.fill(0)
        return entry.copy(
            title = PREFIX + hex(sealed),
            body = "",
            mood = null,
            tags = emptyList(),
            isFavorite = false
        ).also { sealed.fill(0) }
    }

    private fun decryptEntry(entry: DiaryEntry): DiaryEntry {
        if (!isEncryptedEntry(entry)) {
            throw IllegalStateException("Unmigrated plaintext diary row detected. Reopen the vault to resume migration.")
        }
        val sealed = unhex(entry.title.removePrefix(PREFIX))
        val payload = controller.decryptRecord("diary_entry", entry.id, 1, sealed)
        sealed.fill(0)
        val fields = unpack(payload)
        payload.fill(0)
        require(fields.size >= 5) { "Encrypted diary payload is malformed." }
        val count = fields[4].toIntOrNull() ?: throw IllegalArgumentException("Invalid tag count.")
        require(count >= 0 && fields.size == 5 + count) { "Encrypted diary tags are malformed." }
        return entry.copy(
            title = fields[0], body = fields[1],
            mood = fields[2].takeIf { it.isNotEmpty() }?.let(Mood::valueOf),
            isFavorite = fields[3].toBooleanStrict(),
            tags = fields.drop(5)
        )
    }

    private fun encryptFeatureRecord(record: FeatureRecord): FeatureRecord {
        if (isEncryptedFeature(record)) return record
        val payload = pack(
            listOf(record.feature.name, record.title, record.body, record.targetDate ?: "",
                record.status, record.tags.size.toString()) + record.tags
        )
        val sealed = controller.encryptRecord("feature_record", record.id, 1, payload)
        payload.fill(0)
        return record.copy(
            feature = LifelogFeature.JOURNAL,
            title = PREFIX + hex(sealed), body = "", targetDate = null,
            status = "ENCRYPTED", tags = emptyList()
        ).also { sealed.fill(0) }
    }

    private fun decryptFeatureRecord(record: FeatureRecord): FeatureRecord {
        if (!isEncryptedFeature(record)) {
            throw IllegalStateException("Unmigrated plaintext workspace row detected. Reopen the vault to resume migration.")
        }
        val sealed = unhex(record.title.removePrefix(PREFIX))
        val payload = controller.decryptRecord("feature_record", record.id, 1, sealed)
        sealed.fill(0)
        val fields = unpack(payload)
        payload.fill(0)
        require(fields.size >= 6) { "Encrypted workspace payload is malformed." }
        val count = fields[5].toIntOrNull() ?: throw IllegalArgumentException("Invalid workspace tag count.")
        require(count >= 0 && fields.size == 6 + count) { "Encrypted workspace tags are malformed." }
        return record.copy(
            feature = LifelogFeature.valueOf(fields[0]),
            title = fields[1], body = fields[2],
            targetDate = fields[3].takeIf { it.isNotEmpty() },
            status = fields[4], tags = fields.drop(6)
        )
    }

    /**
     * Encrypts one media attachment with the active vault key. The returned envelope is
     * opaque ciphertext and is safe to persist as a private file. The attachment ID is
     * authenticated as AES-GCM record context, preventing ciphertext from being swapped
     * between attachment files.
     *
     * The caller retains ownership of [plaintext] and must clear it when no longer needed.
     */
    fun encryptAttachment(attachmentId: String, plaintext: ByteArray): ByteArray {
        require(attachmentId.isNotBlank() && attachmentId.length <= 200) { "Attachment ID is invalid." }
        require(plaintext.isNotEmpty() && plaintext.size <= MAX_ATTACHMENT_BYTES) {
            "Attachment must be between 1 byte and 25 MiB."
        }
        requireUnlocked()
        return controller.encryptRecord("media_attachment", attachmentId, ATTACHMENT_SCHEMA_VERSION, plaintext)
    }

    /**
     * Decrypts a previously stored attachment envelope. The returned plaintext is owned by
     * the caller and must be cleared after it has been consumed.
     */
    fun decryptAttachment(attachmentId: String, encryptedEnvelope: ByteArray): ByteArray {
        require(attachmentId.isNotBlank() && attachmentId.length <= 200) { "Attachment ID is invalid." }
        require(encryptedEnvelope.isNotEmpty() && encryptedEnvelope.size <= MAX_ATTACHMENT_BYTES + 128) {
            "Encrypted attachment size is invalid."
        }
        requireUnlocked()
        return controller.decryptRecord("media_attachment", attachmentId, ATTACHMENT_SCHEMA_VERSION, encryptedEnvelope)
            .also { plaintext ->
                require(plaintext.isNotEmpty() && plaintext.size <= MAX_ATTACHMENT_BYTES) {
                    plaintext.fill(0)
                    "Decrypted attachment size is invalid."
                }
            }
    }

    private fun requireUnlocked() {
        check(envelopePresent && controller.state == VaultState.UNLOCKED) {
            "LIFELOG vault is locked. Unlock it before accessing private records."
        }
    }

    private fun isEncryptedEntry(entry: DiaryEntry) =
        entry.title.startsWith(PREFIX) && entry.body.isEmpty() &&
            entry.mood == null && entry.tags.isEmpty() && !entry.isFavorite

    private fun isEncryptedFeature(record: FeatureRecord) =
        record.feature == LifelogFeature.JOURNAL && record.title.startsWith(PREFIX) &&
            record.body.isEmpty() && record.targetDate == null &&
            record.status == "ENCRYPTED" && record.tags.isEmpty()

    /** Length-prefixed hex fields avoid delimiter ambiguity and platform-specific serializers. */
    private fun pack(fields: List<String>): ByteArray {
        val packed = buildString {
            fields.forEach { field ->
                val bytes = field.encodeToByteArray()
                require(bytes.size <= MAX_FIELD_BYTES) { "Record field exceeds the supported size." }
                append(bytes.size).append(':').append(hex(bytes)).append(';')
                bytes.fill(0)
            }
        }.encodeToByteArray()
        require(packed.size <= MAX_PAYLOAD_BYTES) { "Record payload exceeds the supported size." }
        return packed
    }

    private fun unpack(bytes: ByteArray): List<String> {
        require(bytes.size <= MAX_PAYLOAD_BYTES) { "Encrypted record payload exceeds the supported size." }
        val encoded = bytes.decodeToString()
        val fields = mutableListOf<String>()
        var cursor = 0
        while (cursor < encoded.length) {
            val colon = encoded.indexOf(':', cursor)
            require(colon > cursor) { "Malformed encrypted record payload." }
            val size = encoded.substring(cursor, colon).toIntOrNull()
                ?: throw IllegalArgumentException("Malformed encrypted record length.")
            require(size >= 0 && size <= MAX_FIELD_BYTES) { "Encrypted record field is too large." }
            val hexStart = colon + 1
            val hexLength = size * 2
            val end = hexStart + hexLength
            require(end < encoded.length && encoded[end] == ';') { "Truncated encrypted record field." }
            val fieldBytes = unhex(encoded.substring(hexStart, end))
            fields += fieldBytes.decodeToString()
            fieldBytes.fill(0)
            cursor = end + 1
        }
        return fields
    }

    private fun hex(bytes: ByteArray): String {
        val digits = "0123456789abcdef"
        return buildString(bytes.size * 2) {
            bytes.forEach { b ->
                val v = b.toInt() and 0xff
                append(digits[v ushr 4]); append(digits[v and 15])
            }
        }
    }

    private fun unhex(value: String): ByteArray {
        require(value.length <= (MAX_PAYLOAD_BYTES + 64) * 2 && value.length % 2 == 0) { "Malformed encrypted payload encoding." }
        return ByteArray(value.length / 2) { i ->
            val high = value[i * 2].digitToIntOrNull(16)
                ?: throw IllegalArgumentException("Malformed encrypted payload encoding.")
            val low = value[i * 2 + 1].digitToIntOrNull(16)
                ?: throw IllegalArgumentException("Malformed encrypted payload encoding.")
            ((high shl 4) or low).toByte()
        }
    }

    private companion object {
        const val PREFIX = "LIFEENC1:"
        const val MAX_FIELD_BYTES = 1_048_576
        const val MAX_PAYLOAD_BYTES = 8_388_608
        const val MAX_ATTACHMENT_BYTES = 25 * 1024 * 1024
        const val ATTACHMENT_SCHEMA_VERSION = 1
    }
}
