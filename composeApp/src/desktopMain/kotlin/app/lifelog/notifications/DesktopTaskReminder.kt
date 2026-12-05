package app.lifelog.notifications

import app.lifelog.domain.FeatureRecord
import app.lifelog.domain.LifelogFeature
import java.awt.SystemTray
import java.awt.TrayIcon
import java.awt.image.BufferedImage
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit
import java.util.prefs.Preferences

/**
 * Local, one-shot desktop task reminders. They are active only while LIFELOG is open.
 * Notification text deliberately excludes task titles and notes.
 */
object DesktopTaskReminder {
    private const val PREF_PREFIX = "task-reminder-"
    private val preferences = Preferences.userNodeForPackage(DesktopTaskReminder::class.java)
    private val executor = Executors.newSingleThreadScheduledExecutor { task ->
        Thread(task, "lifelog-task-reminders").apply { isDaemon = true }
    }
    private val scheduled = ConcurrentHashMap<String, ScheduledFuture<*>>()
    @Volatile private var trayIcon: TrayIcon? = null

    fun restoreAll() {
        installTrayIcon()
        preferences.keys().filter { it.startsWith(PREF_PREFIX) }.forEach { key ->
            val id = decodeId(key.removePrefix(PREF_PREFIX)) ?: return@forEach
            val trigger = preferences.getLong(key, 0L)
            if (trigger > System.currentTimeMillis()) schedule(id, trigger) else preferences.remove(key)
        }
    }

    fun sync(record: FeatureRecord?, removedId: String?) {
        if (removedId != null) cancel(removedId)
        if (record == null || record.feature != LifelogFeature.TASKS) return
        val time = record.tags.firstOrNull { it.startsWith("task-reminder-time:") }
            ?.removePrefix("task-reminder-time:")
        val date = record.targetDate
        if (time.isNullOrBlank() || date.isNullOrBlank() ||
            record.status.uppercase() in setOf("DONE", "COMPLETED", "COMPLETE")) {
            cancel(record.id)
            return
        }
        val trigger = parseTrigger(date, time) ?: return
        if (trigger <= System.currentTimeMillis()) {
            cancel(record.id)
            return
        }
        preferences.putLong(preferenceKey(record.id), trigger)
        schedule(record.id, trigger)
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

    internal fun parseTrigger(date: String, time: String): Long? {
        if (!date.matches(Regex("^\\d{4}-\\d{2}-\\d{2}$")) ||
            !time.matches(Regex("^(?:[01]\\d|2[0-3]):[0-5]\\d$"))) return null
        return runCatching {
            LocalDate.parse(date).atTime(LocalTime.parse(time))
                .atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        }.getOrNull()
    }

    private fun schedule(id: String, trigger: Long) {
        scheduled.remove(id)?.cancel(false)
        scheduled[id] = executor.schedule({
            val key = preferenceKey(id)
            if (preferences.getLong(key, 0L) == trigger) {
                preferences.remove(key)
                showPrivateReminder()
            }
            scheduled.remove(id)
        }, (trigger - System.currentTimeMillis()).coerceAtLeast(1L), TimeUnit.MILLISECONDS)
    }

    private fun cancel(id: String) {
        scheduled.remove(id)?.cancel(false)
        preferences.remove(preferenceKey(id))
    }

    private fun showPrivateReminder() {
        val icon = trayIcon ?: return
        runCatching {
            icon.displayMessage(
                "LIFELOG task reminder",
                "A task reminder is ready. Open LIFELOG to review it.",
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
            val icon = TrayIcon(image, "LIFELOG private task reminders").apply { isImageAutoSize = true }
            SystemTray.getSystemTray().add(icon)
            trayIcon = icon
        }
    }

    private fun preferenceKey(id: String): String = PREF_PREFIX + Base64.getUrlEncoder().withoutPadding()
        .encodeToString(id.toByteArray(Charsets.UTF_8))

    private fun decodeId(value: String): String? = runCatching {
        String(Base64.getUrlDecoder().decode(value), Charsets.UTF_8).takeIf { it.isNotBlank() }
    }.getOrNull()
}
