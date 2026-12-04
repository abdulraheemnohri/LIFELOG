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

    @Test fun habitReminderWeekdaysUseConfiguredDaysAndDefaultToEveryDay() {
        val daily = goal("daily-reminder", "OPEN", null).copy(tags = listOf("habit-reminder:08:30"))
        val weekdays = daily.copy(tags = listOf("habit-reminder:08:30", "habit-days:MON,WED,FRI"))
        assertEquals(emptySet(), FeatureWorkspaceAnalytics.habitReminderDays(daily))
        assertEquals(true, FeatureWorkspaceAnalytics.isHabitReminderDay(daily, "SUN"))
        assertEquals(setOf("MON", "WED", "FRI"), FeatureWorkspaceAnalytics.habitReminderDays(weekdays))
        assertEquals(true, FeatureWorkspaceAnalytics.isHabitReminderDay(weekdays, "WED"))
        assertEquals(false, FeatureWorkspaceAnalytics.isHabitReminderDay(weekdays, "THU"))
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

    @Test fun goalMilestonesRoundTripDatesTitlesAndCompletionState() {
        val record = goal("milestones", "OPEN", null).copy(
            tags = listOf(
                FeatureWorkspaceAnalytics.encodeGoalMilestones(
                    listOf(
                        GoalMilestone("2026-12-12", "Publish version one", true),
                        GoalMilestone("2026-12-05", "Plan the first release", false)
                    )
                )!!
            )
        )
        assertEquals(
            listOf(
                GoalMilestone("2026-12-05", "Plan the first release", false),
                GoalMilestone("2026-12-12", "Publish version one", true)
            ),
            FeatureWorkspaceAnalytics.goalMilestones(record)
        )
        assertEquals(
            "2026-12-05 | Plan the first release | todo\n2026-12-12 | Publish version one | done",
            FeatureWorkspaceAnalytics.goalMilestoneEditorText(record)
        )
    }

    @Test fun milestoneCompletionCanBeMarkedDoneAndReopenedWithoutLosingOtherTags() {
        val record = goal("milestone-actions", "OPEN", null).copy(
            tags = listOf(
                "priority:high",
                FeatureWorkspaceAnalytics.encodeGoalMilestones(
                    listOf(GoalMilestone("2026-12-05", "Prepare", false))
                )!!
            )
        )
        val completed = FeatureWorkspaceAnalytics.updateGoalMilestone(record, 0, true)
        assertEquals(true, FeatureWorkspaceAnalytics.goalMilestones(completed).single().completed)
        assertEquals(true, completed.tags.contains("priority:high"))
        val reopened = FeatureWorkspaceAnalytics.updateGoalMilestone(completed, 0, false)
        assertEquals(false, FeatureWorkspaceAnalytics.goalMilestones(reopened).single().completed)
    }

    @Test fun milestoneEditorRejectsInvalidDatesAndUnknownStates() {
        val invalidDate = runCatching {
            FeatureWorkspaceAnalytics.parseGoalMilestoneEditor("2026-02-30 | Invalid date")
        }
        val invalidState = runCatching {
            FeatureWorkspaceAnalytics.parseGoalMilestoneEditor("2026-12-05 | Ship | maybe")
        }
        assertEquals(true, invalidDate.isFailure)
        assertEquals(true, invalidState.isFailure)
    }

    @Test fun milestoneParserIgnoresMalformedStoredMetadataAndNonGoalRecords() {
        val malformed = goal("bad-milestone", "OPEN", null).copy(
            tags = listOf("goal-milestones:bad^2^Title~2026-12-05^0^Valid")
        )
        val otherFeature = FeatureRecord(
            "other", LifelogFeature.TRAVEL, "Trip", createdAt = now,
            tags = listOf("goal-milestones:2026-12-05^1^Not a goal")
        )
        assertEquals(
            listOf(GoalMilestone("2026-12-05", "Valid", false)),
            FeatureWorkspaceAnalytics.goalMilestones(malformed)
        )
        assertEquals(emptyList(), FeatureWorkspaceAnalytics.goalMilestones(otherFeature))
    }

    @Test fun parsesTravelStopsWithOptionalTimeAndSortsChronologically() {
        val stops = FeatureWorkspaceAnalytics.parseTravelItineraryEditor(
            "2026-12-07 | 14:30 | Lahore Fort | Visit\n2026-12-05 | | Karachi | Start trip"
        )
        assertEquals(
            listOf(
                TravelStop("2026-12-05", null, "Karachi", "Start trip"),
                TravelStop("2026-12-07", "14:30", "Lahore Fort", "Visit")
            ),
            stops
        )
    }

    @Test fun travelItineraryRoundTripsWithoutLosingNarrativeOrCustomTags() {
        val record = FeatureRecord(
            "trip", LifelogFeature.TRAVEL, "Pakistan trip", body = "Trip overview: family visit",
            createdAt = now, tags = listOf("favorite", "summer")
        )
        val stops = listOf(TravelStop("2026-12-05", "08:00", "Karachi", "Depart"))
        val updated = FeatureWorkspaceAnalytics.withTravelItinerary(record, stops)
        assertEquals("Trip overview: family visit", FeatureWorkspaceAnalytics.travelNarrative(updated))
        assertEquals(stops, FeatureWorkspaceAnalytics.travelItinerary(updated))
        assertEquals(record.tags, updated.tags)
        val cleared = FeatureWorkspaceAnalytics.withTravelItinerary(updated, emptyList())
        assertEquals("Trip overview: family visit", cleared.body)
        assertEquals(emptyList(), FeatureWorkspaceAnalytics.travelItinerary(cleared))
    }

    @Test fun travelItineraryRejectsInvalidDatesTimesAndDuplicateStops() {
        assertEquals(true, runCatching {
            FeatureWorkspaceAnalytics.parseTravelItineraryEditor("2026-02-30 | 09:00 | Place")
        }.isFailure)
        assertEquals(true, runCatching {
            FeatureWorkspaceAnalytics.parseTravelItineraryEditor("2026-12-05 | 25:00 | Place")
        }.isFailure)
        assertEquals(true, runCatching {
            FeatureWorkspaceAnalytics.parseTravelItineraryEditor(
                "2026-12-05 | 09:00 | Place\n2026-12-05 | 09:00 | place"
            )
        }.isFailure)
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

    @Test fun capsuleUnlockBoundaryAndMalformedDatesFailClosed() {
        val future = capsule("future", "2026-12-03")
        val dueToday = capsule("today", "2026-12-02")
        val past = capsule("past", "2026-12-01")
        val malformed = capsule("bad", "2026-02-31")
        val undated = capsule("undated", null)
        assertEquals(true, FeatureWorkspaceAnalytics.isCapsuleSealed(future, "2026-12-02"))
        assertEquals(false, FeatureWorkspaceAnalytics.isCapsuleSealed(dueToday, "2026-12-02"))
        assertEquals(false, FeatureWorkspaceAnalytics.isCapsuleSealed(past, "2026-12-02"))
        assertEquals(true, FeatureWorkspaceAnalytics.isCapsuleSealed(malformed, "2026-12-02"))
        assertEquals(true, FeatureWorkspaceAnalytics.isCapsuleSealed(future, "not-a-date"))
        assertEquals(false, FeatureWorkspaceAnalytics.isCapsuleSealed(undated, "2026-12-02"))
        val notCapsule = goal("goal", "OPEN", "2026-12-03")
        assertEquals(false, FeatureWorkspaceAnalytics.isCapsuleSealed(notCapsule, "2026-12-02"))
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

    @Test fun classifiesMilestonesAsUpcomingDueTodayOverdueOrCompleted() {
        val today = "2026-12-02"
        assertEquals(
            MilestoneTiming.UPCOMING,
            FeatureWorkspaceAnalytics.milestoneTiming(GoalMilestone("2026-12-03", "Future", false), today)
        )
        assertEquals(
            MilestoneTiming.DUE_TODAY,
            FeatureWorkspaceAnalytics.milestoneTiming(GoalMilestone(today, "Today", false), today)
        )
        assertEquals(
            MilestoneTiming.OVERDUE,
            FeatureWorkspaceAnalytics.milestoneTiming(GoalMilestone("2026-12-01", "Late", false), today)
        )
        assertEquals(
            MilestoneTiming.COMPLETED,
            FeatureWorkspaceAnalytics.milestoneTiming(GoalMilestone("2026-12-01", "Finished", true), today)
        )
        assertEquals(
            MilestoneTiming.UPCOMING,
            FeatureWorkspaceAnalytics.milestoneTiming(GoalMilestone("bad-date", "Legacy", false), today)
        )
    }

    private fun goal(id: String, status: String, targetDate: String?) = FeatureRecord(
        id, LifelogFeature.GOALS, id, createdAt = now, targetDate = targetDate, status = status
    )

    private fun capsule(id: String, targetDate: String?) = FeatureRecord(
        id, LifelogFeature.CAPSULES, id, createdAt = now, targetDate = targetDate
    )
}
