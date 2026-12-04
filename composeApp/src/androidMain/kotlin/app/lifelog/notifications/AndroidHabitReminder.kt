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
    private const val ACTION = "app.lifelog.action.HABIT_REMINDER"
    private const val CHANNEL_ID = "lifelog_habit_reminders"

    fun schedule(context: Context, habitId: String, time: String) {
        require(habitId.isNotBlank()) { "Habit ID cannot be blank." }
        require(time.matches(Regex("^(?:[01]\\d|2[0-3]):[0-5]\\d$"))) {
            "Habit reminder time must use HH:mm format."
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(PREFIX + habitId, time).apply()
        cancelAlarm(context, habitId)
        if (AndroidDailyReminder.hasNotificationPermission(context)) scheduleNext(context, habitId, time)
    }

    fun cancel(context: Context, habitId: String) {
        cancelAlarm(context, habitId)
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().remove(PREFIX + habitId).apply()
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
                scheduleNext(context, habitId, value)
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
        scheduleNext(context, habitId, time)
    }

    private fun scheduleNext(context: Context, habitId: String, time: String) {
        val parts = time.split(':')
        val hour = parts.getOrNull(0)?.toIntOrNull() ?: return
        val minute = parts.getOrNull(1)?.toIntOrNull() ?: return
        val now = Calendar.getInstance()
        val next = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            if (timeInMillis <= now.timeInMillis) add(Calendar.DAY_OF_YEAR, 1)
        }
        context.getSystemService(AlarmManager::class.java).setAndAllowWhileIdle(
            AlarmManager.RTC_WAKEUP,
            next.timeInMillis,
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
