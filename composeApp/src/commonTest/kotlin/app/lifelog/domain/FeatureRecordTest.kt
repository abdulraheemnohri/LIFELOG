package app.lifelog.domain

import kotlinx.datetime.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class FeatureRecordTest {
    private val createdAt = Instant.parse("2026-12-05T00:00:00Z")

    @Test
    fun acceptsValidTargetDatesIncludingLeapDay() {
        val record = FeatureRecord(
            id = "valid-date",
            feature = LifelogFeature.TASKS,
            title = "Leap day task",
            createdAt = createdAt,
            targetDate = "2028-02-29"
        )
        assertEquals("2028-02-29", record.targetDate)
    }

    @Test
    fun rejectsImpossibleCalendarDates() {
        assertFailsWith<IllegalArgumentException> {
            FeatureRecord(
                id = "invalid-date",
                feature = LifelogFeature.TASKS,
                title = "Invalid date",
                createdAt = createdAt,
                targetDate = "2026-02-29"
            )
        }
        assertFailsWith<IllegalArgumentException> {
            FeatureRecord(
                id = "invalid-month",
                feature = LifelogFeature.FINANCES,
                title = "Invalid month",
                createdAt = createdAt,
                targetDate = "2026-13-01"
            )
        }
    }

    @Test
    fun acceptsMissingTargetDate() {
        val record = FeatureRecord(
            id = "no-date",
            feature = LifelogFeature.NOTES,
            title = "Undated note",
            createdAt = createdAt
        )
        assertEquals(null, record.targetDate)
    }
}
