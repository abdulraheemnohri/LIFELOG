package app.lifelog.data

import android.content.Context
import app.cash.sqldelight.driver.android.AndroidSqliteDriver
import app.cash.sqldelight.db.SqlDriver
import app.lifelog.db.DiaryDatabase

actual fun createDiaryDriver(context: Any?): SqlDriver {
    val appContext = (context as? Context)?.applicationContext
        ?: error("Android Context is required to open the LIFELOG database")
    return AndroidSqliteDriver(
        schema = DiaryDatabase.Schema,
        context = appContext,
        name = "lifelog.db"
    )
}
