package app.lifelog.domain

import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlin.test.Test
import kotlin.test.assertEquals

class LifeInsightsTest {
    @Test fun calculatesRollingMoodWindowsAndWeekChange() {
        val entries = listOf(
            DiaryEntry("today", "Today", "", Instant.parse("2026-12-10T10:00:00Z"), Mood.GOOD),
            DiaryEntry("recent", "Recent", "", Instant.parse("2026-12-05T10:00:00Z"), Mood.GREAT),
            DiaryEntry("previous", "Previous", "", Instant.parse("2026-12-03T10:00:00Z"), Mood.LOW),
            DiaryEntry("month", "Month", "", Instant.parse("2026-11-20T10:00:00Z"), Mood.NEUTRAL),
            DiaryEntry("old", "Old", "", Instant.parse("2026-10-01T10:00:00Z"), Mood.DIFFICULT),
            DiaryEntry("nomood", "No mood", "", Instant.parse("2026-12-10T12:00:00Z"))
        )
        val trend = MoodTrendCalculator.calculate(
            entries,
            LocalDate(2026, 12, 10),
            TimeZone.UTC
        )
        assertEquals(2, trend.entriesLastSevenDays)
        assertEquals(1, trend.entriesPreviousSevenDays)
        assertEquals(4, trend.entriesLastThirtyDays)
        assertEquals(1, trend.weeklyChange)
        assertEquals(1, trend.moodCountsLastSevenDays[Mood.GREAT])
        assertEquals(1, trend.moodCountsLastSevenDays[Mood.GOOD])
    }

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
