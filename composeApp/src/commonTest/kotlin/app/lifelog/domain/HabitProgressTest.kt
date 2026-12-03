package app.lifelog.domain

import kotlinx.datetime.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class HabitProgressTest {
    private fun checkIn(id: String, date: String, habitId: String = "walk"): FeatureRecord =
        FeatureRecord(
            id = id,
            feature = LifelogFeature.GOALS,
            title = "Habit check-in",
            createdAt = Instant.parse("${date}T12:00:00Z"),
            targetDate = date,
            status = "DONE",
            tags = listOf("habit-checkin:$habitId")
        )

    @Test
    fun computesCurrentAndLongestStreakAndDailyState() {
        val records = listOf(
            checkIn("1", "2026-12-01"),
            checkIn("2", "2026-12-02"),
            checkIn("3", "2026-12-03")
        )
        val progress = FeatureWorkspaceAnalytics.habitProgress(records, "walk", "2026-12-03")
        assertEquals(3, progress.totalCheckIns)
        assertEquals(3, progress.currentStreak)
        assertEquals(3, progress.longestStreak)
        assertTrue(progress.completedToday)
    }

    @Test
    fun streakCanContinueThroughYesterdayBeforeTodayIsChecked() {
        val records = listOf(
            checkIn("1", "2026-12-01"),
            checkIn("2", "2026-12-02")
        )
        val progress = FeatureWorkspaceAnalytics.habitProgress(records, "walk", "2026-12-03")
        assertEquals(2, progress.currentStreak)
        assertFalse(progress.completedToday)
    }

    @Test
    fun ignoresOtherHabitsAndDuplicateDates() {
        val records = listOf(
            checkIn("1", "2026-12-02"),
            checkIn("2", "2026-12-02"),
            checkIn("3", "2026-12-03", "read")
        )
        val progress = FeatureWorkspaceAnalytics.habitProgress(records, "walk", "2026-12-03")
        assertEquals(1, progress.totalCheckIns)
        assertEquals(0, progress.currentStreak)
    }
}
