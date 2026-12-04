package app.lifelog.domain

/**
 * Shared tag filtering for record-based workspaces.
 * Reserved application metadata is hidden from user-facing tag chips.
 */
object WorkspaceTagFilter {
    private val reservedPrefixes = listOf(
        "habit-", "habit:", "goal-", "capsule-", "legacy-", "sync-"
    )

    fun availableTags(records: List<FeatureRecord>): List<String> =
        records.asSequence()
            .flatMap { it.tags.asSequence() }
            .map { it.trim() }
            .filter { tag ->
                tag.isNotBlank() &&
                    reservedPrefixes.none { prefix -> tag.startsWith(prefix, ignoreCase = true) }
            }
            .distinctBy { it.lowercase() }
            .sortedBy { it.lowercase() }
            .toList()

    fun matches(record: FeatureRecord, selectedTag: String): Boolean =
        selectedTag == "ALL" || record.tags.any { it.equals(selectedTag, ignoreCase = true) }
}
