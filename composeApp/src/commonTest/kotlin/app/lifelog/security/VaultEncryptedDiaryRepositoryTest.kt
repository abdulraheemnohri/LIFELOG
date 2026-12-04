package app.lifelog.security

import app.lifelog.data.ManagedDiaryRepository
import app.lifelog.domain.DiaryEntry
import app.lifelog.domain.FeatureRecord
import app.lifelog.domain.LifelogFeature
import app.lifelog.domain.Mood
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class VaultEncryptedDiaryRepositoryTest {
    @Test
    fun optionalVaultAllowsPlainLocalUseAndCanBeEnabledLater() = runTest {
        val storage = MemoryRepository()
        val local = VaultEncryptedDiaryRepository(storage) { 1000L }
        local.initialize()
        assertFalse(local.isVaultConfigured)
        assertFalse(local.isUnlocked)

        val entry = DiaryEntry(
            id = "optional-vault-entry",
            title = "Local mode title",
            body = "Saved without setting a passphrase",
            createdAt = Instant.parse("2026-12-03T12:00:00Z"),
            mood = Mood.GOOD,
            tags = listOf("local")
        )
        val feature = FeatureRecord(
            id = "optional-vault-feature",
            feature = LifelogFeature.GOALS,
            title = "Local mode goal",
            body = "A workspace record",
            createdAt = Instant.parse("2026-12-03T12:30:00Z"),
            status = "OPEN"
        )
        local.saveEntry(entry)
        local.saveFeatureRecord(feature)
        assertEquals(entry, local.listEntries().single())
        assertEquals(feature, local.listFeatureRecords().single())
        assertEquals("Local mode title", storage.listEntries().single().title)

        local.createVault("enable optional vault passphrase".toCharArray())
        assertTrue(local.isVaultConfigured)
        assertTrue(local.isUnlocked)
        assertEquals(entry, local.listEntries().single())
        assertEquals(feature, local.listFeatureRecords().single())
        assertTrue(storage.listEntries().single().title.startsWith("LIFEENC1:"))
        assertTrue(storage.listFeatureRecords().single().title.startsWith("LIFEENC1:"))
    }

    @Test
    fun interruptedPlaintextMigrationResumesAfterUnlockWithoutLosingRows() = runTest {
        val storage = MemoryRepository()
        val firstEntry = DiaryEntry(
            id = "migration-first",
            title = "First private row",
            body = "Must remain readable",
            createdAt = Instant.parse("2026-12-03T09:00:00Z"),
            mood = Mood.GOOD
        )
        val secondEntry = DiaryEntry(
            id = "migration-second",
            title = "Second private row",
            body = "Must also remain readable",
            createdAt = Instant.parse("2026-12-03T09:30:00Z"),
            mood = Mood.NEUTRAL
        )
        val workspaceRecord = FeatureRecord(
            id = "migration-goal",
            feature = LifelogFeature.GOALS,
            title = "Private goal",
            body = "Workspace content must migrate too",
            createdAt = Instant.parse("2026-12-03T10:00:00Z"),
            status = "OPEN"
        )
        storage.saveEntry(firstEntry)
        storage.saveEntry(secondEntry)
        storage.saveFeatureRecord(workspaceRecord)
        storage.failOnEntrySaveNumber = 4

        val interrupted = VaultEncryptedDiaryRepository(storage) { 1000L }
        interrupted.initialize()
        var migrationFailed = false
        try {
            interrupted.createVault("migration resume test passphrase".toCharArray())
        } catch (_: Exception) {
            migrationFailed = true
        }
        assertTrue(migrationFailed)
        assertTrue(storage.listEntries().any { it.title.startsWith("LIFEENC1:") })
        assertTrue(storage.listEntries().any { it.title == "Second private row" })

        storage.failOnEntrySaveNumber = null
        val resumed = VaultEncryptedDiaryRepository(storage) { 2000L }
        resumed.initialize()
        resumed.unlockVault("migration resume test passphrase".toCharArray())
        assertEquals(setOf(firstEntry, secondEntry), resumed.listEntries().toSet())
        assertEquals(workspaceRecord, resumed.listFeatureRecords().single())
        assertTrue(storage.listEntries().all { it.title.startsWith("LIFEENC1:") })
        assertTrue(storage.listFeatureRecords().single().title.startsWith("LIFEENC1:"))
    }

    @Test
    fun encryptsExistingRowsAndRestoresThemAfterUnlock() = runTest {
        val storage = MemoryRepository()
        val original = DiaryEntry(
            id = "entry-1",
            title = "Private title",
            body = "Private journal body",
            createdAt = Instant.parse("2026-12-02T10:00:00Z"),
            mood = Mood.GOOD,
            tags = listOf("family", "private"),
            isFavorite = true
        )
        val feature = FeatureRecord(
            id = "dream-1",
            feature = LifelogFeature.DREAMS,
            title = "Private dream",
            body = "Secret details",
            createdAt = Instant.parse("2026-12-02T11:00:00Z"),
            targetDate = "2026-12-03",
            status = "OPEN",
            tags = listOf("sleep")
        )
        storage.saveEntry(original)
        storage.saveFeatureRecord(feature)

        val firstSession = VaultEncryptedDiaryRepository(storage) { 1000L }
        firstSession.initialize()
        firstSession.createVault("a strong test passphrase".toCharArray())

        val rawEntry = storage.listEntries().single()
        val rawFeature = storage.listFeatureRecords().single()
        assertTrue(rawEntry.title.startsWith("LIFEENC1:"))
        assertFalse(rawEntry.title.contains("Private"))
        assertEquals("", rawEntry.body)
        assertEquals(LifelogFeature.JOURNAL, rawFeature.feature)
        assertTrue(rawFeature.title.startsWith("LIFEENC1:"))
        assertFalse(rawFeature.title.contains("dream"))
        assertEquals("", rawFeature.body)

        assertEquals(original, firstSession.listEntries().single())
        assertEquals(feature, firstSession.listFeatureRecords().single())

        firstSession.lockVault()
        val secondSession = VaultEncryptedDiaryRepository(storage) { 2000L }
        secondSession.initialize()
        var blocked = false
        try {
            secondSession.listEntries()
        } catch (_: IllegalStateException) {
            blocked = true
        }
        assertTrue(blocked)

        secondSession.unlockVault("a strong test passphrase".toCharArray())
        assertEquals(original, secondSession.listEntries().single())
        assertEquals(feature, secondSession.listFeatureRecords().single())
    }

    @Test
    fun mediaAttachmentCiphertextIsVaultProtectedAndBoundToItsId() = runTest {
        val storage = MemoryRepository()
        val vault = VaultEncryptedDiaryRepository(storage) { 1000L }
        vault.initialize()
        vault.createVault("media attachment test passphrase".toCharArray())

        val original = "private image bytes".encodeToByteArray()
        val encrypted = vault.encryptAttachment("photo-1", original)
        assertFalse(encrypted.contentEquals(original))
        assertFalse(encrypted.decodeToString().contains("private image"))

        val restored = vault.decryptAttachment("photo-1", encrypted)
        assertTrue(restored.contentEquals(original))
        restored.fill(0)

        var wrongIdRejected = false
        try {
            vault.decryptAttachment("photo-2", encrypted)
        } catch (_: Exception) {
            wrongIdRejected = true
        }
        assertTrue(wrongIdRejected)

        vault.lockVault()
        var lockedRejected = false
        try {
            vault.decryptAttachment("photo-1", encrypted)
        } catch (_: IllegalStateException) {
            lockedRejected = true
        }
        assertTrue(lockedRejected)
        original.fill(0)
        encrypted.fill(0)
    }

    @Test
    fun mediaAttachmentRejectsEmptyOrOversizedPayloads() = runTest {
        val storage = MemoryRepository()
        val vault = VaultEncryptedDiaryRepository(storage) { 1000L }
        vault.initialize()
        vault.createVault("media validation test passphrase".toCharArray())

        var emptyRejected = false
        try {
            vault.encryptAttachment("empty", byteArrayOf())
        } catch (_: IllegalArgumentException) {
            emptyRejected = true
        }
        assertTrue(emptyRejected)

        var oversizedRejected = false
        try {
            vault.encryptAttachment("too-large", ByteArray(25 * 1024 * 1024 + 1))
        } catch (_: IllegalArgumentException) {
            oversizedRejected = true
        }
        assertTrue(oversizedRejected)
    }

    @Test
    fun repositoryPassphraseChangeKeepsDiaryReadable() = runTest {
        val storage = MemoryRepository()
        val original = DiaryEntry(
            id = "rotate-entry",
            title = "Still private",
            body = "Master key must stay the same",
            createdAt = Instant.parse("2026-12-02T10:00:00Z"),
            mood = Mood.GOOD,
            tags = listOf("rotation")
        )
        val first = VaultEncryptedDiaryRepository(storage) { 1000L }
        first.initialize()
        first.createVault("original repository passphrase".toCharArray())
        first.saveEntry(original)
        first.changePassphrase(
            "original repository passphrase".toCharArray(),
            "new repository passphrase".toCharArray()
        )
        assertEquals(original, first.listEntries().single())
        first.lockVault()

        val reopened = VaultEncryptedDiaryRepository(storage) { 2000L }
        reopened.initialize()
        reopened.unlockVault("new repository passphrase".toCharArray())
        assertEquals(original, reopened.listEntries().single())
    }

    @Test
    fun wrongPassphraseDoesNotUnlockVault() = runTest {
        val storage = MemoryRepository()
        val first = VaultEncryptedDiaryRepository(storage) { 1000L }
        first.initialize()
        first.createVault("correct test passphrase".toCharArray())
        first.lockVault()

        val second = VaultEncryptedDiaryRepository(storage) { 2000L }
        second.initialize()
        var rejected = false
        try {
            second.unlockVault("incorrect test passphrase".toCharArray())
        } catch (_: Exception) {
            rejected = true
        }
        assertTrue(rejected)
        assertFalse(second.isUnlocked)
    }


    @Test
    fun recoveryCredentialUnlocksSameVaultAndCanBeRevoked() = runTest {
        val storage = MemoryRepository()
        val original = DiaryEntry(
            id = "recovery-entry",
            title = "Recovery keeps data",
            body = "The original encrypted payload remains readable",
            createdAt = Instant.parse("2026-12-03T10:00:00Z"),
            mood = Mood.GOOD,
            tags = listOf("recovery")
        )
        val first = VaultEncryptedDiaryRepository(storage) { 1000L }
        first.initialize()
        first.createVault("recovery feature passphrase".toCharArray())
        first.saveEntry(original)
        val recoveryKey = first.createRecoveryCredential()
        assertEquals(64, recoveryKey.length)
        assertTrue(recoveryKey.all { it in "0123456789abcdef" })
        assertTrue(first.hasRecoveryCredential)
        first.lockVault()

        val reopened = VaultEncryptedDiaryRepository(storage) { 2000L }
        reopened.initialize()
        assertTrue(reopened.hasRecoveryCredential)
        val incorrectKey = recoveryKey.toCharArray()
        incorrectKey[0] = if (incorrectKey[0] == '0') '1' else '0'
        var incorrectKeyRejected = false
        try {
            reopened.unlockWithRecoveryCredential(incorrectKey)
        } catch (_: Exception) {
            incorrectKeyRejected = true
        }
        assertTrue(incorrectKeyRejected)
        assertFalse(reopened.isUnlocked)
        reopened.unlockWithRecoveryCredential(recoveryKey.toCharArray())
        assertEquals(original, reopened.listEntries().single())

        reopened.removeRecoveryCredential()
        assertFalse(reopened.hasRecoveryCredential)
        reopened.lockVault()

        val afterRevocation = VaultEncryptedDiaryRepository(storage) { 3000L }
        afterRevocation.initialize()
        assertFalse(afterRevocation.hasRecoveryCredential)
        var rejected = false
        try {
            afterRevocation.unlockWithRecoveryCredential(recoveryKey.toCharArray())
        } catch (_: IllegalStateException) {
            rejected = true
        }
        assertTrue(rejected)
        afterRevocation.unlockVault("recovery feature passphrase".toCharArray())
        assertEquals(original, afterRevocation.listEntries().single())
    }

    @Test
    fun vaultIntegrityAuditConfirmsMigratedRows() = runTest {
        val storage = MemoryRepository()
        storage.saveEntry(
            DiaryEntry(
                id = "integrity-entry",
                title = "Integrity title",
                body = "Integrity body",
                createdAt = Instant.parse("2026-12-04T08:00:00Z"),
                mood = Mood.GOOD
            )
        )
        storage.saveFeatureRecord(
            FeatureRecord(
                id = "integrity-feature",
                feature = LifelogFeature.DREAMS,
                title = "Integrity dream",
                body = "Private dream content",
                createdAt = Instant.parse("2026-12-04T08:30:00Z"),
                status = "OPEN"
            )
        )
        val vault = VaultEncryptedDiaryRepository(storage) { 1000L }
        vault.initialize()
        vault.createVault("integrity audit test passphrase".toCharArray())

        val report = vault.verifyVaultIntegrity()
        assertTrue(report.isComplete)
        assertEquals(1, report.totalEntries)
        assertEquals(1, report.validEncryptedEntries)
        assertEquals(1, report.totalFeatureRecords)
        assertEquals(1, report.validEncryptedFeatureRecords)
        assertEquals(0, report.plaintextEntries + report.plaintextFeatureRecords)
        assertEquals(0, report.invalidEncryptedEntries + report.invalidEncryptedFeatureRecords)
    }

    @Test
    fun vaultIntegrityAuditDetectsPlaintextAndTamperedCiphertext() = runTest {
        val storage = MemoryRepository()
        val vault = VaultEncryptedDiaryRepository(storage) { 1000L }
        vault.initialize()
        vault.createVault("integrity failure test passphrase".toCharArray())
        vault.saveEntry(
            DiaryEntry(
                id = "tamper-entry",
                title = "Will be tampered",
                body = "Ciphertext authentication must fail",
                createdAt = Instant.parse("2026-12-04T09:00:00Z")
            )
        )

        val encrypted = storage.listEntries().single()
        val damagedHex = encrypted.title.last().let { if (it == '0') '1' else '0' }
        storage.saveEntry(encrypted.copy(title = encrypted.title.dropLast(1) + damagedHex))
        storage.saveEntry(
            DiaryEntry(
                id = "out-of-band-plaintext",
                title = "Unexpected plaintext",
                body = "Must be detected",
                createdAt = Instant.parse("2026-12-04T09:30:00Z")
            )
        )

        val report = vault.verifyVaultIntegrity()
        assertFalse(report.isComplete)
        assertEquals(2, report.totalEntries)
        assertEquals(1, report.invalidEncryptedEntries)
        assertEquals(1, report.plaintextEntries)
    }

    private class MemoryRepository : ManagedDiaryRepository {
        private val entries = linkedMapOf<String, DiaryEntry>()
        private val features = linkedMapOf<String, FeatureRecord>()
        private val settings = linkedMapOf<String, String>()
        var failOnEntrySaveNumber: Int? = null
        private var entrySaveCount = 0
        override val storageEngine: String = "test-memory"

        override suspend fun initialize() = Unit
        override suspend fun listEntries(): List<DiaryEntry> = entries.values.toList()
        override suspend fun saveEntry(entry: DiaryEntry) {
            entrySaveCount++
            if (entrySaveCount == failOnEntrySaveNumber) throw IllegalStateException("Simulated interrupted migration write")
            entries[entry.id] = entry
        }
        override suspend fun deleteEntry(id: String) { entries.remove(id) }
        override suspend fun readSettings(): Map<String, String> = settings.toMap()
        override suspend fun writeSetting(key: String, value: String) { settings[key] = value }
        override suspend fun listFeatureRecords(feature: LifelogFeature?): List<FeatureRecord> =
            features.values.filter { feature == null || it.feature == feature }
        override suspend fun saveFeatureRecord(record: FeatureRecord) { features[record.id] = record }
        override suspend fun deleteFeatureRecord(id: String) { features.remove(id) }
        override fun close() = Unit
    }
}
