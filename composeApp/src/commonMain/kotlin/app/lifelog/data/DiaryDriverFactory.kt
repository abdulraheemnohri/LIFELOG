package app.lifelog.data

/**
 * Creates the native persistence implementation for the current application target.
 * Android returns a Room-backed repository; Windows returns its own SQLite/JDBC adapter.
 */
expect fun createDiaryRepository(context: Any? = null): ManagedDiaryRepository
