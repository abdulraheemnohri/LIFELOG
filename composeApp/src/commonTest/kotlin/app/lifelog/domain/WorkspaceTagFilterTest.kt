package app.lifelog.domain

import kotlinx.datetime.Instant
import kotlin.test.Test
import kotlin.test.assertEquals

class WorkspaceTagFilterTest {
    private val createdAt = Instant.parse("2026-12-04T10:00:00Z")

    private val records = listOf(
        FeatureRecord(
            "memory", LifelogFeature.MEMORIES, "Family picnic",
            createdAt = createdAt, tags = listOf("family", "Summer")
        ),
        FeatureRecord(
            "trip", LifelogFeature.TRAVEL, "Lahore visit",
            createdAt = createdAt, tags = listOf("travel", "family")
        ),
        FeatureRecord(
            "habit", LifelogFeature.GOALS, "Read daily",
            createdAt = createdAt,
            tags = listOf("reading", "habit-days:MON,TUE", "habit-reminder:08:00", "goal-progress:30")
        )
    )

    @Test
    fun listsDistinctUserTagsAndHidesReservedMetadata() {
        assertEquals(
            listOf("family", "reading", "Summer", "travel"),
            WorkspaceTagFilter.availableTags(records)
        )
    }

    @Test
    fun matchesTagsWithoutCaseSensitivity() {
        assertEquals(true, WorkspaceTagFilter.matches(records[0], "FAMILY"))
        assertEquals(false, WorkspaceTagFilter.matches(records[0], "travel"))
    }

    @Test
    fun allTagSelectionKeepsEveryRecord() {
        assertEquals(true, records.all { WorkspaceTagFilter.matches(it, "ALL") })
    }

    @Test
    fun ignoresBlankAndDuplicateTags() {
        val tagged = records.first().copy(tags = listOf(" ", "work", "Work", "work"))
        assertEquals(listOf("work"), WorkspaceTagFilter.availableTags(listOf(tagged)))
    }
}
