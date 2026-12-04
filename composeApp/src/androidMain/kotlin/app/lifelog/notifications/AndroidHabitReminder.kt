package app.lifelog.notifications

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import app.lifelog.MainActivity
import java.util.Calendar

/**
 * Per-habit local reminders. Each habit has its own stable alarm identity and
 * private preference entry; reminder text deliberately avoids exposing habit titles.
 */
object AndroidHabitReminder {
    private const val PREFS = "lifelog_habit_reminders"
    private const val PREFIX = "time:"
    private const val DAYS_PREFIX = "days:"
    private const val ACTION = "app.lifelog.action.HABIT_REMINDER"
    private const val CHANNEL_ID = "lifelog_habit_reminders"

    fun schedule(context: Context, habitId: String, time: String, days: Set<String> = emptySet()) {
        require(habitId.isNotBlank()) { "Habit ID cannot be blank." }
        require(time.matches(Regex("^(?:[01]\\d|2[0-3]):[0-5]\\d$"))) {
            "Habit reminder time must use HH:mm format."
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(PREFIX + habitId, time)
            .putString(DAYS_PREFIX + habitId, days.filter { it in WEEKDAYS }.sorted().joinToString(",")).apply()
        cancelAlarm(context, habitId)
        if (AndroidDailyReminder.hasNotificationPermission(context)) scheduleNext(context, habitId, time, days)
    }

    fun cancel(context: Context, habitId: String) {
        cancelAlarm(context, habitId)
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().remove(PREFIX + habitId).remove(DAYS_PREFIX + habitId).apply()
        runCatching { NotificationManagerCompat.from(context).cancel(notificationId(habitId)) }
    }

    fun restoreAll(context: Context) {
        if (!AndroidDailyReminder.hasNotificationPermission(context)) return
        val entries = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).all
        entries.forEach { (key, value) ->
            if (key.startsWith(PREFIX) && value is String &&
                value.matches(Regex("^(?:[01]\\d|2[0-3]):[0-5]\\d$"))
            ) {
                val habitId = key.removePrefix(PREFIX)
                val days = entries[DAYS_PREFIX + habitId] as? String
                scheduleNext(context, habitId, value, days.orEmpty().split(",").filter { it in WEEKDAYS }.toSet())
            }
        }
    }

    internal fun fire(context: Context, habitId: String) {
        val preferences = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val time = preferences.getString(PREFIX + habitId, null) ?: return
        if (!AndroidDailyReminder.hasNotificationPermission(context)) return
        val manager = context.getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26) {
            manager.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID,
                    "Habit reminders",
                    NotificationManager.IMPORTANCE_DEFAULT
                ).apply { description = "Private reminders for LIFELOG goals and habits." }
            )
        }
        val openApp = PendingIntent.getActivity(
            context,
            notificationId(habitId),
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_menu_my_calendar)
            .setContentTitle("A LIFELOG habit check-in")
            .setContentText("A habit reminder is ready. Open LIFELOG when you have a moment.")
            .setContentIntent(openApp)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()
        runCatching { NotificationManagerCompat.from(context).notify(notificationId(habitId), notification) }
        val days = preferences.getString(DAYS_PREFIX + habitId, "").orEmpty()
            .split(",").filter { it in WEEKDAYS }.toSet()
        scheduleNext(context, habitId, time, days)
    }

    private fun scheduleNext(context: Context, habitId: String, time: String, configuredDays: Set<String>) {
        val parts = time.split(':')
        val hour = parts.getOrNull(0)?.toIntOrNull() ?: return
        val minute = parts.getOrNull(1)?.toIntOrNull() ?: return
        val allowedDays = configuredDays.ifEmpty { WEEKDAYS }
        val now = Calendar.getInstance()
        var next: Calendar? = null
        for (offset in 0..7) {
            val candidate = Calendar.getInstance().apply {
                add(Calendar.DAY_OF_YEAR, offset)
                set(Calendar.HOUR_OF_DAY, hour)
                set(Calendar.MINUTE, minute)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }
            val dayKey = when (candidate.get(Calendar.DAY_OF_WEEK)) {
                Calendar.MONDAY -> "MON"
                Calendar.TUESDAY -> "TUE"
                Calendar.WEDNESDAY -> "WED"
                Calendar.THURSDAY -> "THU"
                Calendar.FRIDAY -> "FRI"
                Calendar.SATURDAY -> "SAT"
                else -> "SUN"
            }
            if (dayKey in allowedDays && candidate.timeInMillis > now.timeInMillis) {
                next = candidate
                break
            }
        }
        val triggerAt = next?.timeInMillis ?: return
        context.getSystemService(AlarmManager::class.java).setAndAllowWhileIdle(
            AlarmManager.RTC_WAKEUP,
            triggerAt,
            alarmPendingIntent(context, habitId)
        )
    }

    private fun cancelAlarm(context: Context, habitId: String) {
        runCatching {
            context.getSystemService(AlarmManager::class.java)
                .cancel(alarmPendingIntent(context, habitId))
        }
    }

    private fun alarmPendingIntent(context: Context, habitId: String): PendingIntent {
        val intent = Intent(context, AndroidHabitReminderReceiver::class.java)
            .setAction(ACTION)
            .setData(Uri.parse("lifelog-habit://reminder/${Uri.encode(habitId)}"))
            .putExtra("habit_id", habitId)
        return PendingIntent.getBroadcast(
            context,
            habitId.hashCode() and 0x7fffffff,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private val WEEKDAYS = setOf("MON", "TUE", "WED", "THU", "FRI", "SAT", "SUN")

    private fun notificationId(habitId: String): Int =
        7400 + ((habitId.hashCode() and 0x7fffffff) % 1000000)
}

class AndroidHabitReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != "app.lifelog.action.HABIT_REMINDER") return
        val habitId = intent.getStringExtra("habit_id") ?: return
        AndroidHabitReminder.fire(context, habitId)
    }
}
