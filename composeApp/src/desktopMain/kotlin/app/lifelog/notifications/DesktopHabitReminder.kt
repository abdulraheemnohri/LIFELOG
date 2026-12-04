package app.lifelog.notifications

import app.lifelog.domain.FeatureRecord
import app.lifelog.domain.FeatureWorkspaceAnalytics
import app.lifelog.domain.LifelogFeature
import java.awt.SystemTray
import java.awt.TrayIcon
import java.awt.image.BufferedImage
import java.time.Duration
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit
import java.util.prefs.Preferences

/** Local Windows/JVM reminders. They run while LIFELOG is open; no startup task is installed. */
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
            val id = decodeId(key.removePrefix(PREF_PREFIX)) ?: return@forEach
            val saved = preferences.get(key, null) ?: return@forEach
            val parsed = parseSavedSchedule(saved) ?: run {
                preferences.remove(key)
                return@forEach
            }
            schedule(id, parsed.first, parsed.second)
        }
    }

    fun sync(record: FeatureRecord?, removedId: String?) {
        if (removedId != null) { cancel(removedId); return }
        if (record == null || record.feature != LifelogFeature.GOALS) return
        val time = FeatureWorkspaceAnalytics.habitReminderTime(record)
        if (time == null) { cancel(record.id); return }
        val days = record.tags.firstOrNull { it.startsWith("habit-days:") }
            ?.removePrefix("habit-days:")?.split('+', ',')?.map { it.trim().uppercase() }
            ?.filter { it in WEEKDAYS }?.toSet().orEmpty().ifEmpty { WEEKDAYS }
        schedule(record.id, time, days)
    }

    fun shutdown() {
        scheduled.values.forEach { it.cancel(false) }
        scheduled.clear()
        executor.shutdownNow()
        trayIcon?.let { icon -> runCatching { if (SystemTray.isSupported()) SystemTray.getSystemTray().remove(icon) } }
        trayIcon = null
    }

    private fun schedule(id: String, time: String, days: Set<String>) {
        if (!isValidTime(time)) return
        val normalized = days.intersect(WEEKDAYS)
        if (normalized.isEmpty()) return
        val saved = "$time|${normalized.sortedBy(WEEKDAY_ORDER::indexOf).joinToString(",")}"
        preferences.put(preferenceKey(id), saved)
        scheduled.remove(id)?.cancel(false)
        scheduled[id] = executor.schedule({
            showPrivateReminder()
            scheduleNext(id, time, normalized)
        }, millisUntilNext(time, normalized), TimeUnit.MILLISECONDS)
    }

    private fun scheduleNext(id: String, time: String, days: Set<String>) {
        val expected = "$time|${days.sortedBy(WEEKDAY_ORDER::indexOf).joinToString(",")}"
        if (preferences.get(preferenceKey(id), null) != expected) return
        scheduled[id] = executor.schedule({
            showPrivateReminder()
            scheduleNext(id, time, days)
        }, millisUntilNext(time, days), TimeUnit.MILLISECONDS)
    }

    private fun cancel(id: String) {
        scheduled.remove(id)?.cancel(false)
        preferences.remove(preferenceKey(id))
    }

    internal fun nextOccurrence(time: String, days: Set<String>, now: LocalDateTime): LocalDateTime {
        require(isValidTime(time)) { "Reminder time must use HH:mm." }
        require(days.isNotEmpty() && days.all { it in WEEKDAYS }) { "Select at least one valid weekday." }
        val target = LocalTime.parse(time)
        return (0..7).asSequence()
            .map { now.toLocalDate().plusDays(it.toLong()).atTime(target) }
            .first { candidate -> candidate.isAfter(now) && WEEKDAY_ORDER[candidate.dayOfWeek.value - 1] in days }
    }

    private fun millisUntilNext(time: String, days: Set<String>): Long {
        val zone = ZoneId.systemDefault()
        val now = LocalDateTime.now(zone)
        val next = nextOccurrence(time, days, now)
        return Duration.between(now.atZone(zone).toInstant(), next.atZone(zone).toInstant()).toMillis().coerceAtLeast(1L)
    }

    private fun showPrivateReminder() {
        val icon = trayIcon ?: return
        runCatching {
            icon.displayMessage("LIFELOG habit check-in", "A private habit reminder is ready. Open LIFELOG when convenient.", TrayIcon.MessageType.INFO)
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

    private fun preferenceKey(id: String): String = PREF_PREFIX + Base64.getUrlEncoder().withoutPadding()
        .encodeToString(id.toByteArray(Charsets.UTF_8))

    private fun decodeId(value: String): String? = runCatching {
        String(Base64.getUrlDecoder().decode(value), Charsets.UTF_8).takeIf { it.isNotBlank() }
    }.getOrNull()

    private fun parseSavedSchedule(value: String): Pair<String, Set<String>>? {
        val parts = value.split('|', limit = 2)
        val time = parts[0]
        if (!isValidTime(time)) return null
        val days = if (parts.size == 1) WEEKDAYS else parts[1].split(',').filter { it in WEEKDAYS }.toSet()
        return if (days.isEmpty()) null else time to days
    }

    private fun isValidTime(value: String) = value.matches(Regex("^(?:[01]\\d|2[0-3]):[0-5]\\d$"))
    private val WEEKDAY_ORDER = listOf("MON", "TUE", "WED", "THU", "FRI", "SAT", "SUN")
    private val WEEKDAYS = WEEKDAY_ORDER.toSet()
}
