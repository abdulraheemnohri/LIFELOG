package app.lifelog.domain

import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate

/**
 * A persisted item owned by one of LIFELOG's non-journal workspaces.
 * Record fields are plaintext in memory at the domain boundary; platform repositories
 * must pass records through the vault encryption wrapper before database persistence.
 */
data class FeatureRecord(
    val id: String,
    val feature: LifelogFeature,
    val title: String,
    val body: String = "",
    val createdAt: Instant,
    val targetDate: String? = null,
    val status: String = "OPEN",
    val tags: List<String> = emptyList()
) {
    init {
        require(id.isNotBlank()) { "Record ID must not be blank" }
        require(title.isNotBlank()) { "Record title must not be blank" }
        require(status.isNotBlank()) { "Record status must not be blank" }
        require(targetDate?.let { date -> runCatching { LocalDate.parse(date).toString() == date }.getOrDefault(false) } ?: true) {
            "Target date must be a real calendar date in YYYY-MM-DD format"
        }
        require(tags.size <= 30) { "Use up to 30 tags" }
    }
}
