package app.lifelog.data

import app.cash.sqldelight.db.SqlDriver

/**
 * Android: pass an android.content.Context.
 * Desktop: context is ignored and the database is placed in the user's home directory.
 */
expect fun createDiaryDriver(context: Any? = null): SqlDriver
