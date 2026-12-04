package app.lifelog.notifications

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import java.util.Calendar

object AndroidDailyReminder {
    const val PREFS = "lifelog_reminders"
    const val KEY_ENABLED = "daily_enabled"
    const val KEY_TIME = "daily_time"
    const val DEFAULT_TIME = "20:30"
    const val CHANNEL_ID = "lifelog_daily_reminder"
    private const val ALARM_ACTION = "app.lifelog.action.DAILY_REMINDER"
    private const val SNOOZE_ACTION = "app.lifelog.action.SNOOZE_DAILY_REMINDER"
    private const val SNOOZE_FIRE_ACTION = "app.lifelog.action.DAILY_REMINDER_SNOOZE_FIRE"
    private const val NOTIFICATION_ID = 7301
    private const val SNOOZE_REQUEST_CODE = 7302
    private const val SNOOZE_MINUTES = 10L

    fun hasRuntimeNotificationPermission(context: Context): Boolean =
        Build.VERSION.SDK_INT < 33 ||
            context.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    fun hasNotificationPermission(context: Context): Boolean =
        hasRuntimeNotificationPermission(context) && NotificationManagerCompat.from(context).areNotificationsEnabled()

    fun configure(context: Context, enabled: Boolean, time: String) {
        require(parseTime(time) != null) { "Reminder time must use HH:mm format." }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putBoolean(KEY_ENABLED, enabled)
            .putString(KEY_TIME, time)
            .apply()
        if (!enabled || !hasNotificationPermission(context)) {
            cancel(context)
            return
        }
        scheduleNext(context, time)
    }

    fun restoreAfterBoot(context: Context) {
        val preferences = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (preferences.getBoolean(KEY_ENABLED, false) && hasNotificationPermission(context)) {
            scheduleNext(context, preferences.getString(KEY_TIME, DEFAULT_TIME) ?: DEFAULT_TIME)
        }
        AndroidHabitReminder.restoreAll(context)
        AndroidTaskReminder.restoreAll(context)
    }

    fun cancel(context: Context) {
        val manager = context.getSystemService(AlarmManager::class.java)
        manager.cancel(alarmPendingIntent(context))
        val snoozeIntent = Intent(context, AndroidDailyReminderReceiver::class.java).setAction(SNOOZE_FIRE_ACTION)
        val snoozePending = PendingIntent.getBroadcast(context, SNOOZE_REQUEST_CODE, snoozeIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        manager.cancel(snoozePending)
    }

    internal fun scheduleNext(context: Context, time: String) {
        val parsed = parseTime(time) ?: return
        val now = Calendar.getInstance()
        val next = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, parsed.first)
            set(Calendar.MINUTE, parsed.second)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            if (timeInMillis <= now.timeInMillis) add(Calendar.DAY_OF_YEAR, 1)
        }
        val alarmManager = context.getSystemService(AlarmManager::class.java)
        alarmManager.setAndAllowWhileIdle(
            AlarmManager.RTC_WAKEUP,
            next.timeInMillis,
            alarmPendingIntent(context)
        )
    }

    private fun alarmPendingIntent(context: Context): PendingIntent {
        val intent = Intent(context, AndroidDailyReminderReceiver::class.java).setAction(ALARM_ACTION)
        return PendingIntent.getBroadcast(
            context,
            NOTIFICATION_ID,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    internal fun scheduleSnooze(context: Context) {
        val intent = Intent(context, AndroidDailyReminderReceiver::class.java).setAction(SNOOZE_FIRE_ACTION)
        val pending = PendingIntent.getBroadcast(context, SNOOZE_REQUEST_CODE, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val triggerAt = System.currentTimeMillis() + SNOOZE_MINUTES * 60_000L
        context.getSystemService(AlarmManager::class.java).setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pending)
    }

    internal fun parseTime(value: String): Pair<Int, Int>? {
        if (!value.matches(Regex("^(?:[01]\\d|2[0-3]):[0-5]\\d$"))) return null
        return value.substring(0, 2).toInt() to value.substring(3, 5).toInt()
    }

    internal fun showNotification(context: Context) {
        if (!hasNotificationPermission(context)) return
        val manager = context.getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Daily diary reminders", NotificationManager.IMPORTANCE_DEFAULT).apply {
                    description = "A private reminder to write in your LIFELOG diary."
                }
            )
        }
        val openApp = PendingIntent.getActivity(
            context,
            NOTIFICATION_ID,
            Intent(context, app.lifelog.MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val snoozeIntent = Intent(context, AndroidDailyReminderReceiver::class.java).setAction(SNOOZE_ACTION)
        val snooze = PendingIntent.getBroadcast(context, SNOOZE_REQUEST_CODE, snoozeIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_menu_edit)
            .setContentTitle("A moment for your LIFELOG")
            .setContentText("Take a minute to capture what matters today.")
            .setContentIntent(openApp)
            .addAction(android.R.drawable.ic_lock_idle_alarm, "Snooze 10 min", snooze)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()
        runCatching { NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification) }
    }
}

class AndroidDailyReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action == "app.lifelog.action.SNOOZE_DAILY_REMINDER") {
            if (!AndroidDailyReminder.hasNotificationPermission(context)) return
            AndroidDailyReminder.scheduleSnooze(context)
            NotificationManagerCompat.from(context).cancel(7301)
            return
        }
        val preferences = context.getSharedPreferences(AndroidDailyReminder.PREFS, Context.MODE_PRIVATE)
        if (!preferences.getBoolean(AndroidDailyReminder.KEY_ENABLED, false)) return
        if (!AndroidDailyReminder.hasNotificationPermission(context)) return
        AndroidDailyReminder.showNotification(context)
        AndroidDailyReminder.scheduleNext(
            context,
            preferences.getString(AndroidDailyReminder.KEY_TIME, AndroidDailyReminder.DEFAULT_TIME)
                ?: AndroidDailyReminder.DEFAULT_TIME
        )
    }
}

class AndroidDailyReminderBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        when (intent?.action) {
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            Intent.ACTION_DATE_CHANGED,
            Intent.ACTION_MY_PACKAGE_REPLACED -> AndroidDailyReminder.restoreAfterBoot(context)
        }
    }
}
