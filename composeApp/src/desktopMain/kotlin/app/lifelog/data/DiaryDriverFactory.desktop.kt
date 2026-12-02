package app.lifelog.data

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import app.cash.sqldelight.db.SqlDriver
import app.lifelog.db.DiaryDatabase
import java.io.File

private class WindowsSqliteDiaryRepository(
    private val driver: SqlDriver
) : ManagedDiaryRepository, DiaryRepository by SqlDelightDiaryRepository(DiaryDatabase(driver)) {
    override val storageEngine: String = "Windows SQLite · .lifelog/lifelog.db"
    override fun close() = driver.close()
}

/**
 * Windows has an independent SQLite/JDBC database and does not load Android Room classes.
 * Existing Windows database path is retained to avoid abandoning user data.
 */
actual fun createDiaryRepository(context: Any?): ManagedDiaryRepository {
    val directory = File(System.getProperty("user.home"), ".lifelog")
    if (!directory.exists() && !directory.mkdirs()) {
        error("Unable to create LIFELOG data directory: ${directory.absolutePath}")
    }
    val databaseFile = File(directory, "lifelog.db")
    val existed = databaseFile.exists() && databaseFile.length() > 0L
    val driver = JdbcSqliteDriver("jdbc:sqlite:${databaseFile.absolutePath}")
    try {
        if (!existed) DiaryDatabase.Schema.create(driver)
        return WindowsSqliteDiaryRepository(driver)
    } catch (error: Throwable) {
        driver.close()
        throw error
    }
}
