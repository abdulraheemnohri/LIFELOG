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
    fun rejectsMalformedAndOutOfRangeTimes() {
        listOf("", "8:05", "24:00", "12:60", "-1:00", "12:5", "12:00am", " 20:30").forEach {
            assertNull(AndroidDailyReminder.parseTime(it), "Expected invalid time: $it")
        }
    }
}
