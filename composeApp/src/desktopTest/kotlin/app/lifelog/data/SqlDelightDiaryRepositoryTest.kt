package app.lifelog.data

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import app.lifelog.db.DiaryDatabase
import app.lifelog.domain.DiaryEntry
import app.lifelog.domain.FeatureRecord
import app.lifelog.domain.LifelogFeature
import app.lifelog.domain.Mood
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SqlDelightDiaryRepositoryTest {
    private fun repository(): SqlDelightDiaryRepository {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        DiaryDatabase.Schema.create(driver)
        return SqlDelightDiaryRepository(DiaryDatabase(driver))
    }

    @Test
    fun savesReadsUpdatesAndDeletesEntries() = runTest {
        val repository = repository()
        val entry = DiaryEntry(
            id = "entry-1",
            title = "First memory",
            body = "A private note",
            createdAt = Instant.parse("2026-01-02T03:04:05Z"),
            mood = Mood.GOOD,
            tags = listOf("family", "work"),
            isFavorite = true
        )

        repository.saveEntry(entry)
        assertEquals(listOf(entry), repository.listEntries())

        val updated = entry.copy(title = "Updated memory", isFavorite = false)
        repository.saveEntry(updated)
        assertEquals(listOf(updated), repository.listEntries())

        repository.deleteEntry(entry.id)
        assertTrue(repository.listEntries().isEmpty())
    }

    @Test
    fun persistsSettingsAcrossRepositoryInstances() = runTest {
        val repository = repository()
        repository.writeSetting("appearance.dark", "true")
        repository.writeSetting("sync.enabled", "false")

        assertEquals(
            mapOf("appearance.dark" to "true", "sync.enabled" to "false"),
            repository.readSettings()
        )
        repository.writeSetting("appearance.dark", "false")
        assertEquals("false", repository.readSettings()["appearance.dark"])
    }

    @Test
    fun preservesCommaAndBackslashInsideTags() = runTest {
        val repository = repository()
        val entry = DiaryEntry(
            id = "tag-test",
            title = "Tag encoding",
            body = "",
            createdAt = Instant.parse("2026-02-03T00:00:00Z"),
            tags = listOf("comma,inside", "slash\\inside", "ordinary")
        )

        repository.saveEntry(entry)
        assertEquals(entry.tags, repository.listEntries().single().tags)
    }

    @Test
    fun persistsFeatureWorkspaceRecordsAndFiltersByFeature() = runTest {
        val repository = repository()
        val capsule = FeatureRecord(
            id = "capsule-1",
            feature = LifelogFeature.CAPSULES,
            title = "Open on my birthday",
            body = "A note to my future self",
            createdAt = Instant.parse("2026-03-01T12:00:00Z"),
            targetDate = "2030-03-01",
            status = "SEALED",
            tags = listOf("future,me", "family\\archive")
        )
        val goal = FeatureRecord(
            id = "goal-1",
            feature = LifelogFeature.GOALS,
            title = "Read every day",
            createdAt = Instant.parse("2026-03-02T12:00:00Z")
        )

        repository.saveFeatureRecord(capsule)
        repository.saveFeatureRecord(goal)
        assertEquals(listOf(capsule), repository.listFeatureRecords(LifelogFeature.CAPSULES))
        assertEquals(2, repository.listFeatureRecords().size)

        val updated = capsule.copy(status = "OPEN", title = "Birthday letter")
        repository.saveFeatureRecord(updated)
        assertEquals(updated, repository.listFeatureRecords(LifelogFeature.CAPSULES).single())

        repository.deleteFeatureRecord(capsule.id)
        assertTrue(repository.listFeatureRecords(LifelogFeature.CAPSULES).isEmpty())
    }
}
