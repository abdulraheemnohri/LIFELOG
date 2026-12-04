package app.lifelog.domain

/**
 * Applies the journal's local collection controls in one deterministic place.
 * Unknown mood/sort values safely fall back to the unfiltered/newest view.
 */
object JournalFilter {
    fun apply(
        entries: List<DiaryEntry>,
        query: String = "",
        savedOnly: Boolean = false,
        moodName: String = "ALL",
        sortOrder: String = "newest"
    ): List<DiaryEntry> {
        val selectedMood = Mood.entries.firstOrNull { it.name == moodName }
        val matching = entries.filter { entry ->
            (!savedOnly || entry.isFavorite) &&
                (moodName == "ALL" || selectedMood == null || entry.mood == selectedMood) &&
                (query.isBlank() ||
                    entry.title.contains(query, ignoreCase = true) ||
                    entry.body.contains(query, ignoreCase = true) ||
                    entry.tags.any { it.contains(query, ignoreCase = true) })
        }
        return when (sortOrder) {
            "oldest" -> matching.sortedBy { it.createdAt }
            "saved" -> matching.sortedWith(
                compareByDescending<DiaryEntry> { it.isFavorite }
                    .thenByDescending { it.createdAt }
            )
            else -> matching.sortedByDescending { it.createdAt }
        }
    }
}
