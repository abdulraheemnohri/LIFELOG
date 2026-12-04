package app.lifelog.notifications

import java.time.LocalDateTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class DesktopHabitReminderTest {
    @Test
    fun weekdayScheduleSkipsNonSelectedDays() {
        val fridayMorning = LocalDateTime.parse("2026-12-04T08:00:00")
        assertEquals(
            LocalDateTime.parse("2026-12-07T09:30:00"),
            DesktopHabitReminder.nextOccurrence("09:30", setOf("MON"), fridayMorning)
        )
    }

    @Test
    fun selectedDayAfterReminderTimeMovesToFollowingWeek() {
        val mondayAfterTime = LocalDateTime.parse("2026-12-07T10:00:00")
        assertEquals(
            LocalDateTime.parse("2026-12-14T09:30:00"),
            DesktopHabitReminder.nextOccurrence("09:30", setOf("MON"), mondayAfterTime)
        )
    }

    @Test
    fun dailyScheduleCanStillRunLaterToday() {
        val morning = LocalDateTime.parse("2026-12-04T08:00:00")
        assertEquals(
            LocalDateTime.parse("2026-12-04T09:30:00"),
            DesktopHabitReminder.nextOccurrence("09:30", setOf("MON", "TUE", "WED", "THU", "FRI", "SAT", "SUN"), morning)
        )
    }

    @Test
    fun rejectsInvalidTimeAndEmptyWeekdays() {
        val now = LocalDateTime.parse("2026-12-04T08:00:00")
        assertFailsWith<IllegalArgumentException> {
            DesktopHabitReminder.nextOccurrence("25:00", setOf("MON"), now)
        }
        assertFailsWith<IllegalArgumentException> {
            DesktopHabitReminder.nextOccurrence("09:30", emptySet(), now)
        }
    }
}
