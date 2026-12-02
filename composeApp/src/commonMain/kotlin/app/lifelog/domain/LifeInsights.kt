package app.lifelog.domain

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
