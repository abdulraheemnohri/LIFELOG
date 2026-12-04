package app.lifelog.notifications

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class AndroidDailyReminderTimeTest {
    @Test
    fun acceptsValidTwentyFourHourTimes() {
        assertEquals(0 to 0, AndroidDailyReminder.parseTime("00:00"))
        assertEquals(8 to 5, AndroidDailyReminder.parseTime("08:05"))
        assertEquals(20 to 30, AndroidDailyReminder.parseTime("20:30"))
        assertEquals(23 to 59, AndroidDailyReminder.parseTime("23:59"))
    }

    @Test
    fun acceptsQuarterHourReminderTimes() {
        assertEquals(0 to 15, AndroidDailyReminder.parseTime("00:15"))
        assertEquals(6 to 45, AndroidDailyReminder.parseTime("06:45"))
        assertEquals(12 to 15, AndroidDailyReminder.parseTime("12:15"))
        assertEquals(23 to 45, AndroidDailyReminder.parseTime("23:45"))
    }
    @Test
    fun rejectsMalformedAndOutOfRangeTimes() {
        listOf("", "8:05", "24:00", "12:60", "-1:00", "12:5", "12:00am", " 20:30").forEach {
            assertNull(AndroidDailyReminder.parseTime(it), "Expected invalid time: $it")
        }
    }
}


class AndroidTaskReminderDateTest {
    @Test
    fun acceptsValidTaskDueDatesAndTimes() {
        kotlin.test.assertNotNull(AndroidTaskReminder.parseTrigger("2026-12-04", "08:30"))
        kotlin.test.assertNotNull(AndroidTaskReminder.parseTrigger("2028-02-29", "23:59"))
    }

    @Test
    fun rejectsImpossibleDatesAndInvalidTimes() {
        listOf(
            "2026-02-29" to "08:30",
            "2026-13-01" to "08:30",
            "2026-12-04" to "24:00",
            "2026-12-04" to "08:60",
            "not-a-date" to "08:30"
        ).forEach { (date, time) ->
            kotlin.test.assertNull(AndroidTaskReminder.parseTrigger(date, time), "$date $time should be rejected")
        }
    }
}
