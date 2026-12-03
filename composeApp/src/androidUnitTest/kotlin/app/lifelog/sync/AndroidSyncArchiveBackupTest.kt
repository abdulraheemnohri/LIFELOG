package app.lifelog.sync

import app.lifelog.data.DiaryRepository
import app.lifelog.domain.DiaryEntry
import app.lifelog.domain.FeatureRecord
import app.lifelog.domain.LifelogFeature
import kotlinx.datetime.Clock
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AndroidSyncArchiveBackupTest {
    @Test
    fun encryptedBackupContainsAllRecordsAndRestoreIgnoresSyncSelection() = kotlinx.coroutines.runBlocking {
        val now = Clock.System.now()
        val source = MemoryDiaryRepository().apply {
            entries["entry-1"] = DiaryEntry(
                id = "entry-1", title = "Private backup title", body = "Private backup body", createdAt = now
            )
            features["goal-1"] = FeatureRecord(
                id = "goal-1", feature = LifelogFeature.GOALS, title = "Private goal",
                body = "Goal details", createdAt = now, tags = listOf("personal")
            )
            settings["sync.content.diary"] = "false"
            settings["sync.content.goals"] = "false"
        }
        val service = AndroidSyncArchiveService()
        val archive = service.exportEncryptedBackup(source, "backup-passphrase-12".toCharArray())
        try {
            assertFalse(archive.decodeToString().contains("Private backup title"))
            assertFalse(archive.decodeToString().contains("Private goal"))

            val target = MemoryDiaryRepository().apply {
                settings["sync.content.diary"] = "false"
                settings["sync.content.goals"] = "false"
            }
            val result = service.importEncryptedBackup(target, archive, "backup-passphrase-12".toCharArray())
            assertEquals(1, result.importedEntries)
            assertEquals(1, result.importedFeatureRecords)
            assertEquals("Private backup title", target.entries["entry-1"]?.title)
            assertEquals("Private goal", target.features["goal-1"]?.title)

            val second = service.importEncryptedBackup(target, archive, "backup-passphrase-12".toCharArray())
            assertEquals(2, second.unchangedRecords)
            assertTrue(second.conflictingRecordIds.isEmpty())
        } finally {
            archive.fill(0)
        }
    }


    @Test
    fun wrongPassphraseAndModifiedCiphertextAreRejectedWithoutImport() = kotlinx.coroutines.runBlocking {
        val source = MemoryDiaryRepository().apply {
            entries["protected-entry"] = DiaryEntry(
                id = "protected-entry", title = "Integrity check", body = "Do not import on failure",
                createdAt = Clock.System.now()
            )
        }
        val service = AndroidSyncArchiveService()
        val archive = service.exportEncryptedBackup(source, "correct-backup-pass".toCharArray())
        val target = MemoryDiaryRepository()
        try {
            var wrongPassphraseRejected = false
            try {
                service.importEncryptedBackup(target, archive, "incorrect-backup-pass".toCharArray())
            } catch (_: Exception) {
                wrongPassphraseRejected = true
            }
            assertTrue(wrongPassphraseRejected)
            assertTrue(target.entries.isEmpty())

            val tampered = archive.copyOf()
            tampered[tampered.lastIndex] = (tampered.last().toInt() xor 0x01).toByte()
            var tamperingRejected = false
            try {
                service.importEncryptedBackup(target, tampered, "correct-backup-pass".toCharArray())
            } catch (_: Exception) {
                tamperingRejected = true
            }
            assertTrue(tamperingRejected)
            assertTrue(target.entries.isEmpty())
            tampered.fill(0)
        } finally {
            archive.fill(0)
        }
    }

    @Test
    fun restoreRollsBackNewEntriesWhenLaterFeatureWriteFails() = kotlinx.coroutines.runBlocking {
        val now = Clock.System.now()
        val source = MemoryDiaryRepository().apply {
            entries["rollback-entry"] = DiaryEntry(
                id = "rollback-entry", title = "Rollback", body = "Must not remain",
                createdAt = now
            )
            features["rollback-feature"] = FeatureRecord(
                id = "rollback-feature", feature = LifelogFeature.GOALS, title = "Failing goal",
                body = "Force the second write to fail", createdAt = now
            )
        }
        val service = AndroidSyncArchiveService()
        val archive = service.exportEncryptedBackup(source, "rollback-backup-pass".toCharArray())
        val target = MemoryDiaryRepository().apply { failFeatureWrites = true }
        try {
            var failed = false
            try {
                service.importEncryptedBackup(target, archive, "rollback-backup-pass".toCharArray())
            } catch (_: Exception) {
                failed = true
            }
            assertTrue(failed)
            assertTrue(target.entries.isEmpty(), "New diary entry should be rolled back")
            assertTrue(target.features.isEmpty())
        } finally {
            archive.fill(0)
        }
    }

    private class MemoryDiaryRepository : DiaryRepository {
        val entries = linkedMapOf<String, DiaryEntry>()
        val features = linkedMapOf<String, FeatureRecord>()
        val settings = mutableMapOf<String, String>()
        var failFeatureWrites = false
        override suspend fun listEntries() = entries.values.toList()
        override suspend fun saveEntry(entry: DiaryEntry) { entries[entry.id] = entry }
        override suspend fun deleteEntry(id: String) { entries.remove(id) }
        override suspend fun readSettings() = settings.toMap()
        override suspend fun writeSetting(key: String, value: String) { settings[key] = value }
        override suspend fun listFeatureRecords(feature: LifelogFeature?) =
            features.values.filter { feature == null || it.feature == feature }
        override suspend fun saveFeatureRecord(record: FeatureRecord) {
            check(!failFeatureWrites) { "Simulated feature write failure" }
            features[record.id] = record
        }
        override suspend fun deleteFeatureRecord(id: String) { features.remove(id) }
    }
}
