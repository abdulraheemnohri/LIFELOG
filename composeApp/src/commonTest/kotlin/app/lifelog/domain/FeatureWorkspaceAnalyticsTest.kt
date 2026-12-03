package app.lifelog.domain

import kotlinx.datetime.Instant
import kotlinx.datetime.TimeZone
import kotlin.test.Test
import kotlin.test.assertEquals

class FeatureWorkspaceAnalyticsTest {
    private val now = Instant.parse("2026-12-02T10:00:00Z")

    @Test fun groupsMoodCalendarByDayAndCountsEachMood() {
        val entries = listOf(
            DiaryEntry("a", "A", "", now, Mood.GOOD),
            DiaryEntry("b", "B", "", now, Mood.GOOD),
            DiaryEntry("c", "C", "", Instant.parse("2026-12-01T10:00:00Z"), Mood.LOW)
        )
        val days = FeatureWorkspaceAnalytics.moodCalendar(entries)
        assertEquals(2, days.size)
        assertEquals("2026-12-02", days.first().date)
        assertEquals(2, days.first().entryCount)
        assertEquals(2, days.first().moodCounts[Mood.GOOD])
    }

    @Test fun groupsMoodEntriesUsingTheSelectedLocalTimeZone() {
        val entry = DiaryEntry(
            "late-utc", "Late UTC", "",
            Instant.parse("2026-12-01T20:30:00Z"), Mood.GOOD
        )
        val days = FeatureWorkspaceAnalytics.moodCalendar(
            listOf(entry),
            TimeZone.of("Asia/Karachi")
        )
        assertEquals("2026-12-02", days.single().date)
    }

    @Test fun summarizesGoalsAndOverdueItemsWithoutCountingCompletedAsOverdue() {
        val records = listOf(
            goal("1", "OPEN", "2026-12-01"),
            goal("2", "DONE", "2026-12-01"),
            goal("3", "IN_PROGRESS", "2026-12-05"),
            goal("4", "OPEN", null)
        )
        val summary = FeatureWorkspaceAnalytics.goalSummary(records, "2026-12-02")
        assertEquals(4, summary.total)
        assertEquals(1, summary.completed)
        assertEquals(3, summary.active)
        assertEquals(1, summary.overdue)
        assertEquals(25, summary.completionPercent)
    }

    @Test fun readsOnlyValidGoalProgressPercentages() {
        val valid = goal("progress", "OPEN", null).copy(tags = listOf("goal-progress:65"))
        val outOfRange = goal("out-of-range", "OPEN", null).copy(tags = listOf("goal-progress:140"))
        val malformed = goal("malformed", "OPEN", null).copy(tags = listOf("goal-progress:half"))
        val otherFeature = FeatureRecord(
            "other", LifelogFeature.TRAVEL, "Trip", createdAt = now,
            tags = listOf("goal-progress:80")
        )
        assertEquals(65, FeatureWorkspaceAnalytics.goalProgressPercent(valid))
        assertEquals(null, FeatureWorkspaceAnalytics.goalProgressPercent(outOfRange))
        assertEquals(null, FeatureWorkspaceAnalytics.goalProgressPercent(malformed))
        assertEquals(null, FeatureWorkspaceAnalytics.goalProgressPercent(otherFeature))
    }

    @Test fun keepsFutureCapsulesSealedUntilTheirDate() {
        val records = listOf(
            capsule("future", "2026-12-03"),
            capsule("today", "2026-12-02"),
            capsule("past", "2026-12-01"),
            capsule("undated", null)
        )
        val result = FeatureWorkspaceAnalytics.capsules(records, "2026-12-02")
        assertEquals(listOf("future"), result.sealed.map { it.id })
        assertEquals(3, result.available.size)
    }

    @Test fun combinesJournalAndWorkspaceItemsIntoNewestFirstTimeline() {
        val entry = DiaryEntry("entry", "Journal", "", now)
        val record = FeatureRecord(
            "trip", LifelogFeature.TRAVEL, "Trip", createdAt = Instant.parse("2026-12-01T10:00:00Z")
        )
        val timeline = FeatureWorkspaceAnalytics.timeline(listOf(entry), listOf(record), "2026-12-02")
        assertEquals(listOf("entry", "trip"), timeline.map { it.id })
    }

    @Test fun excludesFutureCapsulesFromTimelineUntilUnlockDate() {
        val sealed = capsule("sealed", "2026-12-03")
        val available = capsule("available", "2026-12-02")
        val timeline = FeatureWorkspaceAnalytics.timeline(emptyList(), listOf(sealed, available), "2026-12-02")
        assertEquals(listOf("available"), timeline.map { it.id })
    }

    private fun goal(id: String, status: String, targetDate: String?) = FeatureRecord(
        id, LifelogFeature.GOALS, id, createdAt = now, targetDate = targetDate, status = status
    )

    private fun capsule(id: String, targetDate: String?) = FeatureRecord(
        id, LifelogFeature.CAPSULES, id, createdAt = now, targetDate = targetDate
    )
}
