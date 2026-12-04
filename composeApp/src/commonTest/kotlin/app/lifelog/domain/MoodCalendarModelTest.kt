package app.lifelog.domain

import kotlinx.datetime.Instant
import kotlinx.datetime.Month
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class MoodCalendarModelTest {
    @Test
    fun buildsMondayFirstMonthGridAndCountsMoodEntries() {
        val entries = listOf(
            DiaryEntry("a", "A", "", Instant.parse("2026-12-01T10:00:00Z"), Mood.GOOD),
            DiaryEntry("b", "B", "", Instant.parse("2026-12-01T12:00:00Z"), Mood.GREAT),
            DiaryEntry("c", "C", "", Instant.parse("2026-12-15T09:00:00Z"), Mood.LOW)
        )
        val month = MoodCalendarModel.build(entries, 2026, Month.DECEMBER)
        assertEquals(2, month.moodDays)
        assertEquals(3, month.entriesWithMood)
        assertNull(month.cells.first().date)
        assertEquals(2, month.cells.first { it.date?.dayOfMonth == 1 }.entryCount)
        assertEquals(Mood.GREAT, month.cells.first { it.date?.dayOfMonth == 1 }.primaryMood)
    }

    @Test
    fun mapsMoodEntryCountToHeatmapIntensityTiers() {
        assertEquals(0, MoodCalendarModel.intensityLevel(-1))
        assertEquals(0, MoodCalendarModel.intensityLevel(0))
        assertEquals(1, MoodCalendarModel.intensityLevel(1))
        assertEquals(2, MoodCalendarModel.intensityLevel(2))
        assertEquals(3, MoodCalendarModel.intensityLevel(3))
        assertEquals(3, MoodCalendarModel.intensityLevel(12))
    }

    @Test
    fun shiftsByMultipleMonthsAndAcrossLeapFebruary() {
        assertEquals(2024 to Month.MARCH, MoodCalendarModel.shift(2024, Month.JANUARY, 2))
        assertEquals(2024 to Month.FEBRUARY, MoodCalendarModel.shift(2024, Month.MARCH, -1))
        assertEquals(2025 to Month.JANUARY, MoodCalendarModel.shift(2024, Month.JANUARY, 12))
    }

    @Test
    fun shiftsAcrossYearBoundary() {
        assertEquals(2027 to Month.JANUARY, MoodCalendarModel.shift(2026, Month.DECEMBER, 1))
        assertEquals(2026 to Month.DECEMBER, MoodCalendarModel.shift(2027, Month.JANUARY, -1))
    }
}
