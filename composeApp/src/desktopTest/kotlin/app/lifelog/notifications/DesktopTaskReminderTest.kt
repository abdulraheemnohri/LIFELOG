package app.lifelog.notifications

import kotlin.test.Test
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class DesktopTaskReminderTest {
    @Test
    fun acceptsValidDateAnd24HourTime() {
        assertNotNull(DesktopTaskReminder.parseTrigger("2026-12-20", "18:45"))
    }

    @Test
    fun rejectsMalformedDateAndTime() {
        assertNull(DesktopTaskReminder.parseTrigger("2026/12/20", "18:45"))
        assertNull(DesktopTaskReminder.parseTrigger("2026-12-20", "24:00"))
        assertNull(DesktopTaskReminder.parseTrigger("2026-02-30", "18:45"))
        assertNull(DesktopTaskReminder.parseTrigger("2026-12-20", "8:45"))
    }
}
