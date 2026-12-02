package app.lifelog.data

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import app.cash.sqldelight.db.SqlDriver
import app.lifelog.db.DiaryDatabase
import java.io.File

actual fun createDiaryDriver(context: Any?): SqlDriver {
    val directory = File(System.getProperty("user.home"), ".lifelog")
    if (!directory.exists() && !directory.mkdirs()) {
        error("Unable to create LIFELOG data directory: ${directory.absolutePath}")
    }
    val databaseFile = File(directory, "lifelog.db")
    val existed = databaseFile.exists() && databaseFile.length() > 0L
    val driver = JdbcSqliteDriver("jdbc:sqlite:${databaseFile.absolutePath}")
    if (!existed) DiaryDatabase.Schema.create(driver)
    return driver
}
