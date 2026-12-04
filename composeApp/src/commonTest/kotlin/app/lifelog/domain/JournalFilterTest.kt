package app.lifelog.domain

import kotlinx.datetime.Instant
import kotlin.test.Test
import kotlin.test.assertEquals

class JournalFilterTest {
    private val older = Instant.parse("2026-12-01T10:00:00Z")
    private val newer = Instant.parse("2026-12-03T10:00:00Z")
    private val entries = listOf(
        DiaryEntry("a", "Quiet morning", "Walked in the park", older, Mood.GOOD, listOf("health")),
        DiaryEntry("b", "Big milestone", "Finished the project", newer, Mood.GREAT, listOf("work"), true),
        DiaryEntry("c", "Long day", "Need some rest", newer, Mood.LOW, listOf("health"))
    )

    @Test fun filtersByMoodAndKeepsNewestOrder() {
        val result = JournalFilter.apply(entries, moodName = "LOW")
        assertEquals(listOf("c"), result.map { it.id })
    }

    @Test fun combinesSearchAndSavedOnly() {
        val result = JournalFilter.apply(entries, query = "PROJECT", savedOnly = true)
        assertEquals(listOf("b"), result.map { it.id })
    }

    @Test fun sortsOldestAndSavedFirst() {
        assertEquals(listOf("a", "b", "c"), JournalFilter.apply(entries, sortOrder = "oldest").map { it.id })
        assertEquals(listOf("b", "c", "a"), JournalFilter.apply(entries, sortOrder = "saved").map { it.id })
    }

    @Test fun invalidMoodFallsBackToAllEntries() {
        assertEquals(3, JournalFilter.apply(entries, moodName = "NOT_A_MOOD").size)
    }
}
