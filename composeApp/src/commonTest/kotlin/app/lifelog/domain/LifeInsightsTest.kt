package app.lifelog.domain

import kotlinx.datetime.Instant
import kotlin.test.Test
import kotlin.test.assertEquals

class LifeInsightsTest {
    @Test fun computesDeterministicLocalCounts() {
        val at = Instant.parse("2026-01-01T10:00:00Z")
        val entries = listOf(
            DiaryEntry("1", "one", "", at, Mood.GOOD, listOf("home"), true),
            DiaryEntry("2", "two", "", at, Mood.GOOD, listOf("HOME", "work"))
        )
        val result = LifeInsightsCalculator.calculate(entries)
        assertEquals(2, result.totalEntries)
        assertEquals(1, result.favoriteEntries)
        assertEquals(2, result.moodCounts[Mood.GOOD])
        assertEquals("home", result.topTags.first().first)
        assertEquals(1, result.daysWithEntries)
    }
}
