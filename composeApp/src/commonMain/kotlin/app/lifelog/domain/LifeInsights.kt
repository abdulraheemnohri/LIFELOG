package app.lifelog.domain

import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.minus
import kotlinx.datetime.toLocalDateTime

data class LifeInsights(
    val totalEntries: Int,
    val favoriteEntries: Int,
    val moodCounts: Map<Mood, Int>,
    val topTags: List<Pair<String, Int>>,
    val daysWithEntries: Int
)

/** Deterministic, local-only statistics. No model inference or network access. */
object LifeInsightsCalculator {
    fun calculate(entries: List<DiaryEntry>): LifeInsights {
        val moodCounts = Mood.entries.associateWith { mood -> entries.count { it.mood == mood } }
        val tags = entries.flatMap { it.tags }.groupingBy { it.lowercase() }.eachCount()
            .entries.sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
            .take(8).map { it.key to it.value }
        return LifeInsights(
            totalEntries = entries.size,
            favoriteEntries = entries.count { it.isFavorite },
            moodCounts = moodCounts,
            topTags = tags,
            daysWithEntries = entries.map { it.createdAt.toString().substringBefore('T') }.distinct().size
        )
    }
}

data class MoodTrend(
    val entriesLastSevenDays: Int,
    val entriesPreviousSevenDays: Int,
    val entriesLastThirtyDays: Int,
    val moodCountsLastSevenDays: Map<Mood, Int>
) {
    val weeklyChange: Int
        get() = entriesLastSevenDays - entriesPreviousSevenDays
}

/** Descriptive local mood activity, not a diagnosis or mental-health assessment. */
object MoodTrendCalculator {
    fun calculate(
        entries: List<DiaryEntry>,
        today: LocalDate,
        timeZone: TimeZone = TimeZone.currentSystemDefault()
    ): MoodTrend {
        val dated = entries.mapNotNull { entry ->
            val mood = entry.mood ?: return@mapNotNull null
            entry.createdAt.toLocalDateTime(timeZone).date to mood
        }
        val sevenDaysAgo = today.minus(DatePeriod(days = 6))
        val previousStart = today.minus(DatePeriod(days = 13))
        val previousEnd = today.minus(DatePeriod(days = 7))
        val thirtyDaysAgo = today.minus(DatePeriod(days = 29))
        val lastSeven = dated.filter { (date, _) -> date >= sevenDaysAgo && date <= today }
        val previousSeven = dated.count { (date, _) -> date >= previousStart && date <= previousEnd }
        val lastThirty = dated.count { (date, _) -> date >= thirtyDaysAgo && date <= today }
        return MoodTrend(
            entriesLastSevenDays = lastSeven.size,
            entriesPreviousSevenDays = previousSeven,
            entriesLastThirtyDays = lastThirty,
            moodCountsLastSevenDays = Mood.entries.associateWith { mood ->
                lastSeven.count { it.second == mood }
            }
        )
    }
}
