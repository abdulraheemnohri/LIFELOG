package app.lifelog.notifications

import app.lifelog.domain.FeatureRecord
import app.lifelog.domain.FeatureWorkspaceAnalytics
import app.lifelog.domain.LifelogFeature
import java.awt.SystemTray
import java.awt.TrayIcon
import java.awt.Toolkit
import java.awt.image.BufferedImage
import java.time.Duration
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
            if (isValidTime(time)) schedule(habitId, time)
            else preferences.remove(key)
        }
    }

    fun sync(record: FeatureRecord?, removedId: String?) {
        if (removedId != null) {
            cancel(removedId)
            return
        }
        if (record == null || record.feature != LifelogFeature.GOALS) return
        val time = FeatureWorkspaceAnalytics.habitReminderTime(record)
        if (time == null) cancel(record.id) else schedule(record.id, time)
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

    private fun schedule(habitId: String, time: String) {
        if (!isValidTime(time)) return
        val key = preferenceKey(habitId)
        preferences.put(key, time)
        scheduled.remove(habitId)?.cancel(false)
        val delay = millisUntilNext(time)
        scheduled[habitId] = executor.schedule({
            showPrivateReminder()
            scheduleNext(habitId, time)
        }, delay, TimeUnit.MILLISECONDS)
    }

    private fun scheduleNext(habitId: String, time: String) {
        if (preferences.get(preferenceKey(habitId), null) != time) return
        scheduled[habitId] = executor.schedule({
            showPrivateReminder()
            scheduleNext(habitId, time)
        }, millisUntilNext(time), TimeUnit.MILLISECONDS)
    }

    private fun cancel(habitId: String) {
        scheduled.remove(habitId)?.cancel(false)
        preferences.remove(preferenceKey(habitId))
    }

    private fun millisUntilNext(time: String): Long {
        val target = LocalTime.parse(time)
        val now = LocalDateTime.now()
        var next = now.toLocalDate().atTime(target)
        if (!next.isAfter(now)) next = next.plusDays(1)
        return Duration.between(now, next).toMillis().coerceAtLeast(1L)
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

    private fun isValidTime(value: String): Boolean =
        value.matches(Regex("^(?:[01]\\d|2[0-3]):[0-5]\\d$"))
}
