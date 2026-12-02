package app.lifelog.domain

import kotlinx.datetime.LocalDate

data class MoodDay(
    val date: String,
    val entryCount: Int,
    val moodCounts: Map<Mood, Int>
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
    fun moodCalendar(entries: List<DiaryEntry>): List<MoodDay> =
        entries.groupBy { it.createdAt.toString().substringBefore('T') }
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
        val goals = records.filter { it.feature == LifelogFeature.GOALS }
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
                record.feature == LifelogFeature.CAPSULES &&
                    record.targetDate?.let { isAfter(it, today) } == true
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
