package app.lifelog.domain

/** Pure, deterministic filtering for the unified journal/workspace timeline. */
object TimelineFilter {
    fun apply(
        items: List<TimelineItem>,
        query: String = "",
        source: String = "ALL"
    ): List<TimelineItem> {
        val matching = items.filter { item ->
            (source == "ALL" || if (source.equals("Workspace", true)) !item.source.equals("Journal", true) else item.source.equals(source, ignoreCase = true)) &&
                (query.isBlank() ||
                    item.title.contains(query, ignoreCase = true) ||
                    item.body.contains(query, ignoreCase = true) ||
                    item.source.contains(query, ignoreCase = true) ||
                    item.date.contains(query, ignoreCase = true))
        }
        return matching.sortedByDescending { it.date }
    }
}
