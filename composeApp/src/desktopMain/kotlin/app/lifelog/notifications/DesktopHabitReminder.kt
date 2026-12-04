package app.lifelog.notifications

import app.lifelog.domain.FeatureRecord
import app.lifelog.domain.FeatureWorkspaceAnalytics
import app.lifelog.domain.LifelogFeature
import java.awt.SystemTray
import java.awt.TrayIcon
import java.awt.Toolkit
import java.awt.image.BufferedImage
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit
import java.util.prefs.Preferences

/**
 * Local Windows/JVM per-habit reminders.
 *
 * Preferences retain reminder times between launches. The scheduler is process-local,
 * so reminders are delivered while LIFELOG is running; no background service or
 * Windows startup task is installed. Notification text never exposes habit names.
 */
object DesktopHabitReminder {
    private const val PREF_PREFIX = "habit-time-"
    private const val DAYS_PREFIX = "habit-days-"
    private val preferences = Preferences.userNodeForPackage(DesktopHabitReminder::class.java)
    private val executor = Executors.newSingleThreadScheduledExecutor { task ->
        Thread(task, "lifelog-habit-reminders").apply { isDaemon = true }
    }
    private val scheduled = ConcurrentHashMap<String, ScheduledFuture<*>>()
    @Volatile private var trayIcon: TrayIcon? = null

    fun restoreAll() {
        installTrayIcon()
        preferences.keys().filter { it.startsWith(PREF_PREFIX) }.forEach { key ->
            val encodedId = key.removePrefix(PREF_PREFIX)
            val habitId = decodeId(encodedId) ?: return@forEach
            val time = preferences.get(key, null) ?: return@forEach
            val days = preferences.get(DAYS_PREFIX + encodedId, "").split(",").filter { it in WEEKDAYS }.toSet()
            if (isValidTime(time)) schedule(habitId, time, days)
            else { preferences.remove(key); preferences.remove(DAYS_PREFIX + encodedId) }
        }
    }

    fun sync(record: FeatureRecord?, removedId: String?) {
        if (removedId != null) {
            cancel(removedId)
            return
        }
        if (record == null || record.feature != LifelogFeature.GOALS) return
        val time = FeatureWorkspaceAnalytics.habitReminderTime(record)
        if (time == null) cancel(record.id)
        else schedule(record.id, time, FeatureWorkspaceAnalytics.habitReminderDays(record))
    }

    fun shutdown() {
        scheduled.values.forEach { it.cancel(false) }
        scheduled.clear()
        executor.shutdownNow()
        trayIcon?.let { icon ->
            runCatching { if (SystemTray.isSupported()) SystemTray.getSystemTray().remove(icon) }
        }
        trayIcon = null
    }

    private fun schedule(habitId: String, time: String, days: Set<String>) {
        if (!isValidTime(time)) return
        val key = preferenceKey(habitId)
        preferences.put(key, time)
        val encodedId = key.removePrefix(PREF_PREFIX)
        preferences.put(DAYS_PREFIX + encodedId, days.sorted().joinToString(","))
        scheduled.remove(habitId)?.cancel(false)
        val delay = millisUntilNext(time, days)
        scheduled[habitId] = executor.schedule({
            showPrivateReminder()
            scheduleNext(habitId, time, days)
        }, delay, TimeUnit.MILLISECONDS)
    }

    private fun scheduleNext(habitId: String, time: String, days: Set<String>) {
        if (preferences.get(preferenceKey(habitId), null) != time) return
        val encodedId = preferenceKey(habitId).removePrefix(PREF_PREFIX)
        if (preferences.get(DAYS_PREFIX + encodedId, "") != days.sorted().joinToString(",")) return
        scheduled[habitId] = executor.schedule({
            showPrivateReminder()
            scheduleNext(habitId, time, days)
        }, millisUntilNext(time, days), TimeUnit.MILLISECONDS)
    }

    private fun cancel(habitId: String) {
        scheduled.remove(habitId)?.cancel(false)
        preferences.remove(preferenceKey(habitId))
    }

    private fun millisUntilNext(time: String, configuredDays: Set<String>): Long {
        val target = LocalTime.parse(time)
        val now = LocalDateTime.now()
        val allowedDays = configuredDays.ifEmpty { WEEKDAYS }
        for (offset in 0..7) {
            val candidateDate = LocalDate.now().plusDays(offset.toLong())
            if (candidateDate.dayOfWeek.name.take(3) !in allowedDays) continue
            val candidate = candidateDate.atTime(target)
            if (candidate.isAfter(now)) return Duration.between(now, candidate).toMillis().coerceAtLeast(1L)
        }
        return Duration.ofDays(1).toMillis()
    }

    private fun showPrivateReminder() {
        val icon = trayIcon ?: return
        runCatching {
            icon.displayMessage(
                "LIFELOG habit check-in",
                "A private habit reminder is ready. Open LIFELOG when convenient.",
                TrayIcon.MessageType.INFO
            )
        }
    }

    private fun installTrayIcon() {
        if (!SystemTray.isSupported() || trayIcon != null) return
        runCatching {
            val image = BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB)
            val graphics = image.createGraphics()
            graphics.color = java.awt.Color(40, 170, 220)
            graphics.fillRoundRect(1, 1, 14, 14, 5, 5)
            graphics.dispose()
            val icon = TrayIcon(image, "LIFELOG private habit reminders").apply { isImageAutoSize = true }
            SystemTray.getSystemTray().add(icon)
            trayIcon = icon
        }
    }

    private fun preferenceKey(habitId: String): String =
        PREF_PREFIX + Base64.getUrlEncoder().withoutPadding()
            .encodeToString(habitId.toByteArray(Charsets.UTF_8))

    private fun decodeId(encoded: String): String? = runCatching {
        String(Base64.getUrlDecoder().decode(encoded), Charsets.UTF_8).takeIf { it.isNotBlank() }
    }.getOrNull()

    private val WEEKDAYS = setOf("MON", "TUE", "WED", "THU", "FRI", "SAT", "SUN")

    private fun isValidTime(value: String): Boolean =
        value.matches(Regex("^(?:[01]\\d|2[0-3]):[0-5]\\d$"))
}
