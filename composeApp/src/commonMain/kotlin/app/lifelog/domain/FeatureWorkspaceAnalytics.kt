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

data class HabitDay(
    val date: String,
    val weekday: String,
    val scheduled: Boolean,
    val completed: Boolean,
    val isToday: Boolean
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

data class GoalMilestone(
    val date: String,
    val title: String,
    val completed: Boolean
)

/** A user-authored stop in a travel plan. No geocoding or network lookup is performed. */
data class TravelStop(
    val date: String,
    val time: String?,
    val place: String,
    val note: String = ""
)

enum class MilestoneTiming { UPCOMING, DUE_TODAY, OVERDUE, COMPLETED }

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

    private const val TRAVEL_ITINERARY_MARKER = "[[LIFELOG_TRAVEL_ITINERARY_V1]]"

    /** Reads a structured itinerary embedded in the encrypted Travel record body. */
    fun travelItinerary(record: FeatureRecord): List<TravelStop> {
        if (record.feature != LifelogFeature.TRAVEL) return emptyList()
        val block = record.body.substringAfter(TRAVEL_ITINERARY_MARKER, missingDelimiterValue = "")
        if (block.isEmpty()) return emptyList()
        return block.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.mapNotNull { line ->
            val parts = line.split('|', limit = 4).map { it.trim() }
            if (parts.size < 3) return@mapNotNull null
            val date = runCatching { LocalDate.parse(parts[0]).toString() }.getOrNull() ?: return@mapNotNull null
            val time = parts[1].takeIf { it.isNotEmpty() }?.takeIf(::isValidReminderTime)
            if (parts[1].isNotEmpty() && time == null) return@mapNotNull null
            if (parts[2].isBlank()) return@mapNotNull null
            TravelStop(date, time, parts[2], parts.getOrElse(3) { "" })
        }.take(100).sortedWith(compareBy<TravelStop> { it.date }.thenBy { it.time ?: "99:99" }).toList()
    }

    fun travelItineraryEditorText(record: FeatureRecord): String =
        travelItinerary(record).joinToString("\n") {
            "${it.date} | ${it.time.orEmpty()} | ${it.place} | ${it.note}"
        }

    /** Encodes a validated itinerary while preserving the separately edited narrative. */
    fun travelBodyWithItinerary(narrative: String, stops: List<TravelStop>): String {
        require(stops.size <= 100) { "Use no more than 100 itinerary stops." }
        val validated = parseTravelItineraryEditor(stops.joinToString("\n") {
            "${it.date} | ${it.time.orEmpty()} | ${it.place} | ${it.note}"
        })
        val block = if (validated.isEmpty()) "" else TRAVEL_ITINERARY_MARKER + "\n" +
            validated.joinToString("\n") { "${it.date} | ${it.time.orEmpty()} | ${it.place} | ${it.note}" }
        return listOf(narrative.trimEnd(), block).filter { it.isNotBlank() }.joinToString("\n\n")
    }

    /** Removes the machine-readable itinerary block, leaving the user's narrative intact. */
    fun travelNarrative(record: FeatureRecord): String =
        if (record.feature != LifelogFeature.TRAVEL) record.body
        else record.body.substringBefore(TRAVEL_ITINERARY_MARKER).trimEnd()

    /** Parses editor rows: YYYY-MM-DD | HH:mm (optional) | place | note (optional). */
    fun parseTravelItineraryEditor(text: String): List<TravelStop> {
        val lines = text.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toList()
        require(lines.size <= 100) { "Use no more than 100 itinerary stops." }
        val stops = lines.map { line ->
            val parts = line.split('|', limit = 4).map { it.trim() }
            require(parts.size >= 3 && parts[2].isNotBlank()) {
                "Use YYYY-MM-DD | HH:mm (optional) | place | note (optional)."
            }
            val date = runCatching { LocalDate.parse(parts[0]).toString() }.getOrNull()
                ?: throw IllegalArgumentException("Travel stop dates must be valid YYYY-MM-DD dates.")
            val time = parts[1].takeIf { it.isNotBlank() }
            require(time == null || isValidReminderTime(time)) { "Travel stop time must use 24-hour HH:mm format." }
            TravelStop(date, time, parts[2], parts.getOrElse(3) { "" })
        }
        require(stops.map { Triple(it.date, it.time, it.place.lowercase()) }.distinct().size == stops.size) {
            "Remove duplicate travel stops with the same date, time and place."
        }
        return stops.sortedWith(compareBy<TravelStop> { it.date }.thenBy { it.time ?: "99:99" })
    }

    /** Replaces only the structured itinerary block and preserves the narrative. */
    fun withTravelItinerary(record: FeatureRecord, stops: List<TravelStop>): FeatureRecord {
        require(record.feature == LifelogFeature.TRAVEL) { "Itinerary data belongs to Travel records." }
        return record.copy(body = travelBodyWithItinerary(travelNarrative(record), stops))
    }

    /** Optional per-habit reminder metadata stored as habit-reminder:HH:mm. */
    fun habitReminderTime(record: FeatureRecord): String? {
        if (record.feature != LifelogFeature.GOALS || isHabitCheckIn(record)) return null
        return record.tags.firstOrNull { it.startsWith("habit-reminder:") }
            ?.removePrefix("habit-reminder:")
            ?.takeIf(::isValidReminderTime)
    }

    /** Canonical MON..SUN reminder days; a missing/empty schedule means every day. */
    fun habitReminderDays(record: FeatureRecord): Set<String> {
        if (record.feature != LifelogFeature.GOALS || isHabitCheckIn(record)) return emptySet()
        val valid = setOf("MON", "TUE", "WED", "THU", "FRI", "SAT", "SUN")
        val configured = record.tags.firstOrNull { it.startsWith("habit-days:") }
            ?.removePrefix("habit-days:")
            ?.split('+', ',')
            ?.map { it.trim().uppercase() }
            ?.filter { it in valid }
            ?.toSet()
            .orEmpty()
        return configured
    }

    /** True when the configured habit schedule includes the supplied MON..SUN day key. */
    fun isHabitReminderDay(record: FeatureRecord, weekday: String): Boolean {
        val days = habitReminderDays(record)
        return days.isEmpty() || weekday.uppercase() in days
    }

    /** Replaces only reminder metadata; unrelated tags are preserved. */
    fun withHabitReminderTime(record: FeatureRecord, time: String?): FeatureRecord {
        require(record.feature == LifelogFeature.GOALS && !isHabitCheckIn(record)) { "Reminders can only be configured on habit records." }
        require(time == null || isValidReminderTime(time)) { "Reminder time must use 24-hour HH:mm format." }
        val tags = record.tags.filterNot { it.startsWith("habit-reminder:") }.toMutableList()
        if (time != null) tags += "habit-reminder:$time"
        return record.copy(tags = tags)
    }

    /** Optional user-entered dream capture metadata; ratings use a 1–5 scale. */
    fun dreamSleepQuality(record: FeatureRecord): Int? =
        record.takeIf { it.feature == LifelogFeature.DREAMS }?.tags
            ?.firstOrNull { it.startsWith("dream-sleep-quality:") }
            ?.removePrefix("dream-sleep-quality:")?.toIntOrNull()?.takeIf { it in 1..5 }

    fun dreamLucidity(record: FeatureRecord): Int? =
        record.takeIf { it.feature == LifelogFeature.DREAMS }?.tags
            ?.firstOrNull { it.startsWith("dream-lucidity:") }
            ?.removePrefix("dream-lucidity:")?.toIntOrNull()?.takeIf { it in 1..5 }

    /** Replace dream ratings while preserving custom tags and unrelated metadata. */
    fun withDreamCaptureMetadata(record: FeatureRecord, sleepQuality: Int?, lucidity: Int?): FeatureRecord {
        require(record.feature == LifelogFeature.DREAMS) { "Dream metadata belongs to dream records." }
        require(sleepQuality == null || sleepQuality in 1..5) { "Sleep quality must be from 1 to 5." }
        require(lucidity == null || lucidity in 1..5) { "Lucidity must be from 1 to 5." }
        val tags = record.tags.filterNot {
            it.startsWith("dream-sleep-quality:") || it.startsWith("dream-lucidity:")
        }.toMutableList()
        sleepQuality?.let { tags += "dream-sleep-quality:$it" }
        lucidity?.let { tags += "dream-lucidity:$it" }
        return record.copy(tags = tags)
    }

    private fun isValidReminderTime(value: String): Boolean =
        value.matches(Regex("^(?:[01]\\d|2[0-3]):[0-5]\\d$"))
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

    /** Reads milestone metadata from a goal's single reserved tag. */
    fun goalMilestones(record: FeatureRecord): List<GoalMilestone> {
        if (record.feature != LifelogFeature.GOALS) return emptyList()
        val payload = record.tags.firstOrNull { it.startsWith("goal-milestones:") }
            ?.removePrefix("goal-milestones:")
            ?: return emptyList()
        return payload.split('~').mapNotNull { item ->
            val parts = item.split('^', limit = 3)
            if (parts.size != 3 || parts[1] !in setOf("0", "1") || parts[2].isBlank()) return@mapNotNull null
            val date = runCatching { LocalDate.parse(parts[0]).toString() }.getOrNull() ?: return@mapNotNull null
            GoalMilestone(date, parts[2], parts[1] == "1")
        }.take(50).sortedBy { it.date }
    }

    /** Parses editor lines in the form YYYY-MM-DD | milestone title | done (done is optional). */
    fun parseGoalMilestoneEditor(text: String): List<GoalMilestone> {
        val lines = text.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toList()
        require(lines.size <= 50) { "Use no more than 50 milestones." }
        return lines.map { line ->
            val parts = line.split('|', limit = 3).map { it.trim() }
            require(parts.size >= 2 && parts[1].isNotBlank()) {
                "Use YYYY-MM-DD | milestone title | done (optional)."
            }
            val date = runCatching { LocalDate.parse(parts[0]).toString() }.getOrNull()
                ?: throw IllegalArgumentException("Milestone dates must use a valid YYYY-MM-DD date.")
            val completed = parts.getOrNull(2)?.let {
                when (it.lowercase()) {
                    "", "todo", "open", "0" -> false
                    "done", "complete", "completed", "1" -> true
                    else -> throw IllegalArgumentException("Milestone status must be done or todo.")
                }
            } ?: false
            GoalMilestone(date, parts[1].replace('^', ' ').replace('~', ' ').replace(',', ' '), completed)
        }
    }

    fun milestoneTiming(milestone: GoalMilestone, today: String): MilestoneTiming {
        if (milestone.completed) return MilestoneTiming.COMPLETED
        val dueDate = runCatching { LocalDate.parse(milestone.date) }.getOrNull()
            ?: return MilestoneTiming.UPCOMING
        val currentDate = runCatching { LocalDate.parse(today) }.getOrNull()
            ?: return MilestoneTiming.UPCOMING
        return when {
            dueDate < currentDate -> MilestoneTiming.OVERDUE
            dueDate == currentDate -> MilestoneTiming.DUE_TODAY
            else -> MilestoneTiming.UPCOMING
        }
    }

    fun goalMilestoneEditorText(record: FeatureRecord): String =
        goalMilestones(record).joinToString("\n") {
            "${it.date} | ${it.title} | ${if (it.completed) "done" else "todo"}"
        }

    fun updateGoalMilestone(record: FeatureRecord, index: Int, completed: Boolean): FeatureRecord {
        require(record.feature == LifelogFeature.GOALS) { "Milestones belong to goals." }
        val milestones = goalMilestones(record).toMutableList()
        require(index in milestones.indices) { "Milestone does not exist." }
        milestones[index] = milestones[index].copy(completed = completed)
        val encoded = encodeGoalMilestones(milestones)
        val tags = record.tags.filterNot { it.startsWith("goal-milestones:") } + listOfNotNull(encoded)
        return record.copy(tags = tags)
    }

    fun encodeGoalMilestones(milestones: List<GoalMilestone>): String? {
        if (milestones.isEmpty()) return null
        require(milestones.size <= 50) { "Use no more than 50 milestones." }
        val payload = milestones.joinToString("~") { milestone ->
            val date = LocalDate.parse(milestone.date).toString()
            val title = milestone.title.trim().replace('^', ' ').replace('~', ' ').replace(',', ' ')
            require(title.isNotBlank()) { "Milestone titles cannot be blank." }
            "$date^${if (milestone.completed) "1" else "0"}^$title"
        }
        return "goal-milestones:$payload"
    }

    /** Returns a validated optional progress percentage stored on a goal record. */
    fun goalProgressPercent(record: FeatureRecord): Int? {
        if (record.feature != LifelogFeature.GOALS) return null
        return record.tags.firstOrNull { it.startsWith("goal-progress:") }
            ?.removePrefix("goal-progress:")
            ?.toIntOrNull()
            ?.takeIf { it in 0..100 }
    }

    /** Returns the last seven calendar days in chronological order for a habit card. */
    fun habitWeek(records: List<FeatureRecord>, habitId: String, today: String): List<HabitDay> {
        val todayDate = runCatching { LocalDate.parse(today) }.getOrNull() ?: return emptyList()
        val habit = records.firstOrNull { it.id == habitId && it.feature == LifelogFeature.GOALS }
        val scheduledDays = habit?.let(::scheduledWeekdays).orEmpty()
        val completedDates = records.asSequence()
            .filter { it.feature == LifelogFeature.GOALS && isHabitCheckIn(it) && it.tags.contains("habit-checkin:$habitId") }
            .mapNotNull { it.targetDate?.let { date -> runCatching { LocalDate.parse(date) }.getOrNull() } }
            .filter { it <= todayDate }
            .toSet()
        val names = mapOf("MON" to "Mon", "TUE" to "Tue", "WED" to "Wed", "THU" to "Thu", "FRI" to "Fri", "SAT" to "Sat", "SUN" to "Sun")
        return (6 downTo 0).map { offset ->
            val date = todayDate.plus(kotlinx.datetime.DatePeriod(days = -offset))
            val weekday = date.dayOfWeek.name.take(3)
            HabitDay(
                date = date.toString(),
                weekday = names[weekday] ?: weekday,
                scheduled = scheduledDays.isEmpty() || weekday in scheduledDays,
                completed = date in completedDates,
                isToday = date == todayDate
            )
        }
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

    /**
     * Returns true when a capsule must remain hidden.
     *
     * Invalid stored dates fail closed: without a valid unlock date, the app
     * cannot safely decide that the capsule is ready to reveal.
     * This is an application visibility rule, not a cryptographic access-control boundary.
     */
    fun isCapsuleSealed(record: FeatureRecord, today: String): Boolean {
        if (record.feature != LifelogFeature.CAPSULES) return false
        val unlockDate = record.targetDate ?: return false
        val currentDate = runCatching { LocalDate.parse(today) }.getOrNull() ?: return true
        val parsedUnlockDate = runCatching { LocalDate.parse(unlockDate) }.getOrNull() ?: return true
        return parsedUnlockDate > currentDate
    }

    fun capsules(records: List<FeatureRecord>, today: String): CapsuleAvailability {
        val capsules = records.filter { it.feature == LifelogFeature.CAPSULES }
        val sealed = capsules.filter { isCapsuleSealed(it, today) }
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
                    isCapsuleSealed(record, today)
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
