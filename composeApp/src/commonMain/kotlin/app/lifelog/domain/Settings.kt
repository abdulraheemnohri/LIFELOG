package app.lifelog.domain

enum class ThemeMode { SYSTEM, LIGHT, DARK }
enum class LockTimeout(val label: String) { IMMEDIATE("Immediately"), ONE_MINUTE("1 minute"), FIVE_MINUTES("5 minutes"), FIFTEEN_MINUTES("15 minutes") }

data class LifelogSettings(
    val theme: ThemeMode = ThemeMode.SYSTEM,
    val biometricUnlock: Boolean = true,
    val autoLock: LockTimeout = LockTimeout.ONE_MINUTE,
    val notifications: Boolean = true,
    val dailyReminder: Boolean = false,
    val reminderTime: String = "20:30",
    val haptics: Boolean = true,
    val compactLayout: Boolean = false,
    val automaticSync: Boolean = false,
    val syncOnWifiOnly: Boolean = true,
    val includeMediaInSync: Boolean = false,
    val analyticsEnabled: Boolean = false,
    val crashReportsEnabled: Boolean = false
)
