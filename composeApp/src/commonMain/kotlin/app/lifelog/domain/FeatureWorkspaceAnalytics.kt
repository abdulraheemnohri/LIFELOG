package app.lifelog.domain

import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

data class MoodDay(
    val date: String,
    val entryCount: Int,
    val moodCounts: Map<Mood, Int>
)

data class HabitProgress(
    val totalCheckIns: Int,
    val currentStreak: Int,
    val longestStreak: Int,
    val completedToday: Boolean,
    val checkInsLastSevenDays: Int,
    val scheduledDaysLastSevenDays: Int = 7
)

data class WorkspaceSummary(
    val total: Int,
    val completed: Int,
    val active: Int,
    val overdue: Int
) {
    val completionPercent: Int
        get() = if (total == 0) 0 else (completed * 100) / total
}

data class CapsuleAvailability(
    val available: List<FeatureRecord>,
    val sealed: List<FeatureRecord>
)

data class TimelineItem(
    val id: String,
    val title: String,
    val body: String,
    val date: String,
    val source: String
)

/** Deterministic workspace calculations. No AI, network access or background service. */
object FeatureWorkspaceAnalytics {
    fun moodCalendar(
        entries: List<DiaryEntry>,
        timeZone: TimeZone = TimeZone.currentSystemDefault()
    ): List<MoodDay> =
        entries.filter { it.mood != null }.groupBy { it.createdAt.toLocalDateTime(timeZone).date.toString() }
            .map { (date, dayEntries) ->
                MoodDay(
                    date = date,
                    entryCount = dayEntries.size,
                    moodCounts = Mood.entries.associateWith { mood ->
                        dayEntries.count { it.mood == mood }
                    }
                )
            }
            .sortedByDescending { it.date }

    fun goalSummary(records: List<FeatureRecord>, today: String): WorkspaceSummary {
        val goals = records.filter { it.feature == LifelogFeature.GOALS && !isHabitCheckIn(it) }
        val completed = goals.count { isCompleted(it.status) }
        val overdue = goals.count { record ->
            !isCompleted(record.status) && record.targetDate?.let { isBefore(it, today) } == true
        }
        return WorkspaceSummary(
            total = goals.size,
            completed = completed,
            active = goals.size - completed,
            overdue = overdue
        )
    }

    /** Returns a readable weekly schedule stored as a habit-days:MON,TUE,... tag. */
    fun habitScheduleLabel(record: FeatureRecord): String {
        val schedule = record.tags.firstOrNull { it.startsWith("habit-days:") }
            ?.removePrefix("habit-days:")
            ?.split('+', ',')
            ?.map { it.trim().uppercase() }
            ?.filter { it in setOf("MON", "TUE", "WED", "THU", "FRI", "SAT", "SUN") }
            ?.distinct()
            .orEmpty()
        if (schedule.isEmpty()) return "Every day"
        val order = listOf("MON", "TUE", "WED", "THU", "FRI", "SAT", "SUN")
        val names = mapOf("MON" to "Mon", "TUE" to "Tue", "WED" to "Wed", "THU" to "Thu", "FRI" to "Fri", "SAT" to "Sat", "SUN" to "Sun")
        return order.filter { it in schedule }.joinToString(", ") { names.getValue(it) }
    }

    /** Returns a validated optional progress percentage stored on a goal record. */
    fun goalProgressPercent(record: FeatureRecord): Int? {
        if (record.feature != LifelogFeature.GOALS) return null
        return record.tags.firstOrNull { it.startsWith("goal-progress:") }
            ?.removePrefix("goal-progress:")
            ?.toIntOrNull()
            ?.takeIf { it in 0..100 }
    }

    fun habitProgress(records: List<FeatureRecord>, habitId: String, today: String): HabitProgress {
        val dates = records.asSequence()
            .filter { it.feature == LifelogFeature.GOALS && isHabitCheckIn(it) && it.tags.contains("habit-checkin:$habitId") }
            .mapNotNull { it.targetDate?.let { date -> runCatching { LocalDate.parse(date) }.getOrNull() } }
            .toSet()
        val todayDate = runCatching { LocalDate.parse(today) }.getOrNull()
            ?: return HabitProgress(dates.size, 0, longestStreak(dates), false, 0, 0)
        // A future-dated check-in must never inflate completed-day or streak metrics.
        val completedDates = dates.filterTo(mutableSetOf()) { it <= todayDate }
        val habit = records.firstOrNull { it.id == habitId && it.feature == LifelogFeature.GOALS }
        val scheduledDays = habit?.let(::scheduledWeekdays).orEmpty()
        fun isScheduled(date: LocalDate): Boolean =
            scheduledDays.isEmpty() || date.dayOfWeek.name.take(3) in scheduledDays
        val completedToday = todayDate in completedDates
        val windowDates = (0..6).map { offset -> todayDate.plus(kotlinx.datetime.DatePeriod(days = -offset)) }
        val scheduledDaysLastSevenDays = windowDates.count(::isScheduled)
        val checkInsLastSevenDays = windowDates.count { it in completedDates && isScheduled(it) }
        // For legacy habits without an explicit schedule, an unchecked current day
        // remains pending until it is completed; yesterday's streak is preserved.
        // Explicit schedules still evaluate the most recent scheduled opportunity.
        var cursor = if (scheduledDays.isEmpty() && !completedToday) {
            todayDate.plus(kotlinx.datetime.DatePeriod(days = -1))
        } else todayDate
        var current = 0
        var examined = 0
        while (examined < 3660) {
            if (isScheduled(cursor)) {
                if (cursor in completedDates) current++ else break
            }
            cursor = cursor.plus(kotlinx.datetime.DatePeriod(days = -1))
            examined++
        }
        val longest = longestScheduledStreak(completedDates, ::isScheduled)
        return HabitProgress(completedDates.size, current, longest, completedToday, checkInsLastSevenDays, scheduledDaysLastSevenDays)
    }

    private fun scheduledWeekdays(record: FeatureRecord): Set<String> =
        record.tags.firstOrNull { it.startsWith("habit-days:") }
            ?.removePrefix("habit-days:")
            ?.split('+', ',')
            ?.map { it.trim().uppercase() }
            ?.filter { it in setOf("MON", "TUE", "WED", "THU", "FRI", "SAT", "SUN") }
            ?.toSet()
            .orEmpty()

    private fun longestScheduledStreak(
        dates: Set<LocalDate>,
        isScheduled: (LocalDate) -> Boolean
    ): Int {
        if (dates.isEmpty()) return 0
        val ordered = dates.sorted()
        var longest = 0
        var run = 0
        var previous: LocalDate? = null
        ordered.forEach { date ->
            val prior = previous
            if (prior == null) {
                run = 1
            } else {
                var cursor = prior.plus(kotlinx.datetime.DatePeriod(days = 1))
                var connected = true
                while (cursor < date) {
                    if (isScheduled(cursor) && cursor !in dates) {
                        connected = false
                        break
                    }
                    cursor = cursor.plus(kotlinx.datetime.DatePeriod(days = 1))
                }
                run = if (connected) run + 1 else 1
            }
            if (run > longest) longest = run
            previous = date
        }
        return longest
    }

    private fun longestStreak(dates: Set<LocalDate>): Int {
        var longest = 0
        var run = 0
        var previous: LocalDate? = null
        dates.sorted().forEach { date ->
            run = if (previous != null && previous!!.plus(kotlinx.datetime.DatePeriod(days = 1)) == date) run + 1 else 1
            if (run > longest) longest = run
            previous = date
        }
        return longest
    }

    private fun isHabitCheckIn(record: FeatureRecord): Boolean =
        record.tags.any { it.startsWith("habit-checkin:") }

    fun capsules(records: List<FeatureRecord>, today: String): CapsuleAvailability {
        val capsules = records.filter { it.feature == LifelogFeature.CAPSULES }
        val sealed = capsules.filter { record ->
            record.targetDate?.let { isAfter(it, today) } == true
        }
        return CapsuleAvailability(
            available = capsules - sealed.toSet(),
            sealed = sealed
        )
    }

    fun timeline(entries: List<DiaryEntry>, records: List<FeatureRecord>, today: String): List<TimelineItem> {
        val diaryItems = entries.map {
            TimelineItem(it.id, it.title, it.body, it.createdAt.toString(), "Journal")
        }
        val workspaceItems = records
            .filterNot { record ->
                isHabitCheckIn(record) ||
                    (record.feature == LifelogFeature.CAPSULES &&
                        record.targetDate?.let { isAfter(it, today) } == true)
            }
            .map {
            TimelineItem(it.id, it.title, it.body, it.createdAt.toString(), it.feature.label)
        }
        return (diaryItems + workspaceItems).sortedByDescending { it.date }
    }

    private fun isCompleted(status: String): Boolean =
        status.trim().uppercase() in setOf("DONE", "COMPLETED", "COMPLETE", "ACHIEVED")

    private fun isBefore(candidate: String, today: String): Boolean =
        runCatching { LocalDate.parse(candidate) < LocalDate.parse(today) }.getOrDefault(false)

    private fun isAfter(candidate: String, today: String): Boolean =
        runCatching { LocalDate.parse(candidate) > LocalDate.parse(today) }.getOrDefault(false)
}
