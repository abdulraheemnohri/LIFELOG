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

    private class MemoryRepository : ManagedDiaryRepository {
        private val entries = linkedMapOf<String, DiaryEntry>()
        private val features = linkedMapOf<String, FeatureRecord>()
        private val settings = linkedMapOf<String, String>()
        override val storageEngine: String = "test-memory"

        override suspend fun initialize() = Unit
        override suspend fun listEntries(): List<DiaryEntry> = entries.values.toList()
        override suspend fun saveEntry(entry: DiaryEntry) { entries[entry.id] = entry }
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
