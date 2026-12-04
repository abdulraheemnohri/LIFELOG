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
        assertEquals(1, progress.currentStreak)
    }
    @Test
    fun countsUniqueCheckInsInRollingSevenDayWindowAndExcludesFutureDates() {
        val records = listOf(
            checkIn("1", "2026-11-27"),
            checkIn("2", "2026-11-28"),
            checkIn("3", "2026-11-29"),
            checkIn("4", "2026-12-01"),
            checkIn("5", "2026-12-02"),
            checkIn("6", "2026-12-03"),
            checkIn("7", "2026-12-04")
        )
        val progress = FeatureWorkspaceAnalytics.habitProgress(records, "walk", "2026-12-03")
        assertEquals(6, progress.totalCheckIns)
        assertEquals(3, progress.currentStreak)
        assertEquals(3, progress.longestStreak)
        assertEquals(6, progress.checkInsLastSevenDays)
    }

    @Test
    fun displaysCustomWeeklyHabitScheduleInCalendarOrder() {
        val habit = FeatureRecord(
            id = "custom",
            feature = LifelogFeature.GOALS,
            title = "Exercise",
            createdAt = Instant.parse("2026-12-01T12:00:00Z"),
            tags = listOf("habit-days:FRI+MON+WED+MON")
        )
        assertEquals("Mon, Wed, Fri", FeatureWorkspaceAnalytics.habitScheduleLabel(habit))
    }

    @Test
    fun defaultsUnconfiguredHabitScheduleToEveryDay() {
        val habit = FeatureRecord(
            id = "daily",
            feature = LifelogFeature.GOALS,
            title = "Read",
            createdAt = Instant.parse("2026-12-01T12:00:00Z")
        )
        assertEquals("Every day", FeatureWorkspaceAnalytics.habitScheduleLabel(habit))
    }

    @Test
    fun weeklyScheduleSkipsRestDaysWhenCalculatingStreakAndConsistency() {
        val habit = FeatureRecord(
            id = "scheduled-walk",
            feature = LifelogFeature.GOALS,
            title = "Walk",
            createdAt = Instant.parse("2026-11-30T12:00:00Z"),
            tags = listOf("habit-days:MON+WED+FRI")
        )
        val records = listOf(
            habit,
            checkIn("mon", "2026-11-30", "scheduled-walk"),
            checkIn("wed", "2026-12-02", "scheduled-walk")
        )
        val progress = FeatureWorkspaceAnalytics.habitProgress(records, "scheduled-walk", "2026-12-03")
        assertEquals(2, progress.currentStreak)
        assertEquals(2, progress.longestStreak)
        assertEquals(2, progress.checkInsLastSevenDays)
        assertEquals(3, progress.scheduledDaysLastSevenDays)
        assertFalse(progress.completedToday)
    }

    @Test
    fun missedScheduledDayBreaksStreakButRestDaysDoNot() {
        val habit = FeatureRecord(
            id = "scheduled-read",
            feature = LifelogFeature.GOALS,
            title = "Read",
            createdAt = Instant.parse("2026-11-30T12:00:00Z"),
            tags = listOf("habit-days:MON+WED+FRI")
        )
        val records = listOf(
            habit,
            checkIn("fri", "2026-11-27", "scheduled-read"),
            checkIn("mon", "2026-11-30", "scheduled-read")
        )
        val progress = FeatureWorkspaceAnalytics.habitProgress(records, "scheduled-read", "2026-12-03")
        assertEquals(0, progress.currentStreak)
        assertEquals(2, progress.longestStreak)
    }

    @Test
    fun habitWeekShowsScheduledCompletedAndRestDaysChronologically() {
        val habit = FeatureRecord(
            id = "week-habit",
            feature = LifelogFeature.GOALS,
            title = "Exercise",
            createdAt = Instant.parse("2026-12-01T12:00:00Z"),
            tags = listOf("habit-days:MON+WED+FRI")
        )
        val records = listOf(
            habit,
            checkIn("mon", "2026-11-30", "week-habit"),
            checkIn("wed", "2026-12-02", "week-habit"),
            checkIn("future", "2026-12-04", "week-habit")
        )
        val week = FeatureWorkspaceAnalytics.habitWeek(records, "week-habit", "2026-12-03")
        assertEquals(7, week.size)
        assertEquals("2026-11-27", week.first().date)
        assertEquals("2026-12-03", week.last().date)
        assertTrue(week.first().scheduled)
        assertFalse(week.first().completed)
        assertTrue(week[3].completed)
        assertTrue(week[5].completed)
        assertTrue(week.last().isToday)
        assertFalse(week.last().scheduled)
        assertFalse(week.any { it.date == "2026-12-04" })
    }

    @Test
    fun habitWeekUsesEveryDayWhenNoScheduleExistsAndIgnoresOtherHabits() {
        val habit = FeatureRecord(
            id = "daily-habit",
            feature = LifelogFeature.GOALS,
            title = "Read",
            createdAt = Instant.parse("2026-12-01T12:00:00Z")
        )
        val week = FeatureWorkspaceAnalytics.habitWeek(
            listOf(habit, checkIn("other", "2026-12-03", "different-habit")),
            "daily-habit",
            "2026-12-03"
        )
        assertEquals(7, week.size)
        assertTrue(week.all { it.scheduled })
        assertFalse(week.last().completed)
    }

    @Test
    fun habitWeekReturnsEmptyForInvalidDate() {
        assertTrue(FeatureWorkspaceAnalytics.habitWeek(emptyList(), "walk", "not-a-date").isEmpty())
    }

    @Test
    fun storesAndReplacesValidHabitReminderWithoutTouchingOtherTags() {
        val habit = FeatureRecord(
            id = "reminder-habit",
            feature = LifelogFeature.GOALS,
            title = "Walk",
            createdAt = Instant.parse("2026-12-01T12:00:00Z"),
            tags = listOf("habit-days:MON+WED+FRI", "custom:keep")
        )
        val configured = FeatureWorkspaceAnalytics.withHabitReminderTime(habit, "07:05")
        assertEquals("07:05", FeatureWorkspaceAnalytics.habitReminderTime(configured))
        assertTrue(configured.tags.contains("habit-days:MON+WED+FRI"))
        assertTrue(configured.tags.contains("custom:keep"))
        val changed = FeatureWorkspaceAnalytics.withHabitReminderTime(configured, "21:45")
        assertEquals("21:45", FeatureWorkspaceAnalytics.habitReminderTime(changed))
        assertEquals(1, changed.tags.count { it.startsWith("habit-reminder:") })
        val cleared = FeatureWorkspaceAnalytics.withHabitReminderTime(changed, null)
        assertEquals(null, FeatureWorkspaceAnalytics.habitReminderTime(cleared))
        assertFalse(cleared.tags.any { it.startsWith("habit-reminder:") })
    }

    @Test
    fun rejectsInvalidReminderTimesAndNonHabitRecords() {
        val habit = FeatureRecord(
            id = "reminder-habit",
            feature = LifelogFeature.GOALS,
            title = "Read",
            createdAt = Instant.parse("2026-12-01T12:00:00Z")
        )
        listOf("24:00", "12:60", "7:05", "noon", "09:15:00").forEach { invalid ->
            kotlin.test.assertFailsWith<IllegalArgumentException> {
                FeatureWorkspaceAnalytics.withHabitReminderTime(habit, invalid)
            }
        }
        val journalLike = habit.copy(feature = LifelogFeature.MEMORIES)
        kotlin.test.assertFailsWith<IllegalArgumentException> {
            FeatureWorkspaceAnalytics.withHabitReminderTime(journalLike, "08:00")
        }
    }

    @Test
    fun ignoresMalformedStoredReminderMetadata() {
        val habit = FeatureRecord(
            id = "malformed-reminder",
            feature = LifelogFeature.GOALS,
            title = "Stretch",
            createdAt = Instant.parse("2026-12-01T12:00:00Z"),
            tags = listOf("habit-reminder:25:99")
        )
        assertEquals(null, FeatureWorkspaceAnalytics.habitReminderTime(habit))
    }

}
