package app.lifelog.data

import app.lifelog.domain.DiaryEntry

/**
 * Persistence boundary. Production adapters must encrypt data before it leaves the process
 * and must never persist diary plaintext in logs or sync metadata.
 */
interface DiaryRepository {
    suspend fun listEntries(): List<DiaryEntry>
    suspend fun saveEntry(entry: DiaryEntry)
    suspend fun deleteEntry(id: String)
    suspend fun readSettings(): Map<String, String>
    suspend fun writeSetting(key: String, value: String)
}
