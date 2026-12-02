package app.lifelog.data

/**
 * Platform-owned repository lifecycle.
 *
 * Android owns and closes a Room database. Windows owns and closes its JDBC SQLite
 * connection. The shared UI only depends on DiaryRepository operations.
 */
interface ManagedDiaryRepository : DiaryRepository, AutoCloseable {
    val storageEngine: String
    override fun close()
}
