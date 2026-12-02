package app.lifelog.data

import app.lifelog.db.DiaryDatabase
import app.lifelog.domain.DiaryEntry
import app.lifelog.domain.Mood
import kotlinx.datetime.Instant

/**
 * Durable SQLite-backed repository. This adapter stores plain text locally and is
 * intentionally NOT advertised as an encrypted vault until the crypto layer is wired.
 */
class SqlDelightDiaryRepository(private val database: DiaryDatabase) : DiaryRepository {
    private val queries = database.diaryEntryQueries

    override suspend fun listEntries(): List<DiaryEntry> =
        queries.selectAll().executeAsList().map { row ->
            DiaryEntry(
                id = row.id,
                title = row.title,
                body = row.body,
                createdAt = Instant.parse(row.created_at),
                mood = row.mood?.let(Mood::valueOf),
                tags = decodeTags(row.tags),
                isFavorite = row.is_favorite != 0L
            )
        }

    override suspend fun saveEntry(entry: DiaryEntry) {
        queries.upsert(
            id = entry.id,
            title = entry.title,
            body = entry.body,
            created_at = entry.createdAt.toString(),
            mood = entry.mood?.name,
            tags = encodeTags(entry.tags),
            is_favorite = if (entry.isFavorite) 1L else 0L
        )
    }

    override suspend fun deleteEntry(id: String) {
        queries.deleteById(id)
    }

    override suspend fun readSettings(): Map<String, String> =
        queries.selectAllSettings().executeAsList().associate { it.setting_key to it.setting_value }

    override suspend fun writeSetting(key: String, value: String) {
        require(key.isNotBlank()) { "Setting key must not be blank" }
        queries.upsertSetting(setting_key = key, setting_value = value)
    }

    private fun encodeTags(tags: List<String>): String =
        tags.joinToString(separator = ",") { tag ->
            tag.replace("\\", "\\\\").replace(",", "\\,")
        }

    private fun decodeTags(encoded: String): List<String> {
        if (encoded.isEmpty()) return emptyList()
        val result = mutableListOf<String>()
        val current = StringBuilder()
        var escaped = false
        for (char in encoded) {
            when {
                escaped -> { current.append(char); escaped = false }
                char == '\\' -> escaped = true
                char == ',' -> { result += current.toString(); current.clear() }
                else -> current.append(char)
            }
        }
        if (escaped) current.append('\\')
        result += current.toString()
        return result
    }
}
