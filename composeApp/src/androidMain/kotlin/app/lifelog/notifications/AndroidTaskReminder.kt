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
import app.lifelog.domain.FeatureRecord
import app.lifelog.domain.LifelogFeature
import java.util.Calendar

/** One-shot, privacy-preserving task reminders. Titles and note content are never placed in notifications. */
object AndroidTaskReminder {
    private const val PREFS = "lifelog_task_reminders"
    private const val ACTION = "app.lifelog.action.TASK_REMINDER"
    private const val CHANNEL = "lifelog_task_reminders"

    fun sync(context: Context, record: FeatureRecord?, removedId: String?) {
        if (removedId != null) cancel(context, removedId)
        if (record == null || record.feature != LifelogFeature.TASKS) return
        val time = record.tags.firstOrNull { it.startsWith("task-reminder-time:") }
            ?.removePrefix("task-reminder-time:")
        val date = record.targetDate
        if (time.isNullOrBlank() || date.isNullOrBlank() || record.status.uppercase() in setOf("DONE", "COMPLETED", "COMPLETE")) {
            cancel(context, record.id)
            return
        }
        require(time.matches(Regex("^(?:[01]\\d|2[0-3]):[0-5]\\d$"))) { "Task reminder time must use HH:mm." }
        val trigger = parseTrigger(date, time) ?: throw IllegalArgumentException("Task reminder date must be a valid YYYY-MM-DD date.")
        cancel(context, record.id)
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putLong(record.id, trigger).apply()
        if (AndroidDailyReminder.hasNotificationPermission(context) && trigger > System.currentTimeMillis()) {
            schedule(context, record.id, trigger)
        }
    }

    fun cancel(context: Context, taskId: String) {
        runCatching {
            context.getSystemService(AlarmManager::class.java).cancel(pendingIntent(context, taskId))
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove(taskId).apply()
        runCatching { NotificationManagerCompat.from(context).cancel(notificationId(taskId)) }
    }

    fun restoreAll(context: Context) {
        if (!AndroidDailyReminder.hasNotificationPermission(context)) return
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).all.forEach { (id, value) ->
            val trigger = value as? Long ?: return@forEach
            if (trigger > System.currentTimeMillis()) schedule(context, id, trigger)
            else context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove(id).apply()
        }
    }

    internal fun fire(context: Context, taskId: String) {
        val preferences = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (!preferences.contains(taskId)) return
        preferences.edit().remove(taskId).apply()
        if (!AndroidDailyReminder.hasNotificationPermission(context)) return
        val manager = context.getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL, "Task reminders", NotificationManager.IMPORTANCE_DEFAULT).apply {
                    description = "Private one-time reminders for LIFELOG tasks."
                }
            )
        }
        val openApp = PendingIntent.getActivity(
            context, notificationId(taskId),
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_menu_my_calendar)
            .setContentTitle("A LIFELOG task is due")
            .setContentText("Open LIFELOG to review your task.")
            .setContentIntent(openApp)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()
        runCatching { NotificationManagerCompat.from(context).notify(notificationId(taskId), notification) }
    }

    private fun parseTrigger(date: String, time: String): Long? {
        if (!date.matches(Regex("^\\d{4}-\\d{2}-\\d{2}$"))) return null
        return runCatching {
            val parts = date.split("-").map(String::toInt)
            val clock = time.split(":").map(String::toInt)
            Calendar.getInstance().apply {
                isLenient = false
                set(Calendar.YEAR, parts[0])
                set(Calendar.MONTH, parts[1] - 1)
                set(Calendar.DAY_OF_MONTH, parts[2])
                set(Calendar.HOUR_OF_DAY, clock[0])
                set(Calendar.MINUTE, clock[1])
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }.timeInMillis
        }.getOrNull()
    }

    private fun schedule(context: Context, taskId: String, trigger: Long) {
        context.getSystemService(AlarmManager::class.java).setAndAllowWhileIdle(
            AlarmManager.RTC_WAKEUP, trigger, pendingIntent(context, taskId)
        )
    }

    private fun pendingIntent(context: Context, taskId: String): PendingIntent {
        val intent = Intent(context, AndroidTaskReminderReceiver::class.java)
            .setAction(ACTION)
            .setData(Uri.parse("lifelog-task://reminder/${Uri.encode(taskId)}"))
            .putExtra("task_id", taskId)
        return PendingIntent.getBroadcast(
            context, taskId.hashCode() and 0x7fffffff, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun notificationId(taskId: String): Int = 1_750_000 + ((taskId.hashCode() and 0x7fffffff) % 500_000)
}

class AndroidTaskReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != "app.lifelog.action.TASK_REMINDER") return
        val taskId = intent.getStringExtra("task_id") ?: return
        AndroidTaskReminder.fire(context, taskId)
    }
}
