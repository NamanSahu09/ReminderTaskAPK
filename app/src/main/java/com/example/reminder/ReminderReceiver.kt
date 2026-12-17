package com.example.reminder

import android.Manifest
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.example.reminder.data.AppDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class ReminderReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val taskId = intent.getLongExtra(ReminderScheduler.EXTRA_TASK_ID, -1L)
        if (taskId == -1L) return
        val pending = goAsync()

        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val dao = AppDatabase.get(context).taskDao()
                val task = dao.getById(taskId)
                if (task == null || task.done) return@launch

                val manager = NotificationManagerCompat.from(context)
                if (ActivityCompat.checkSelfPermission(
                        context, Manifest.permission.POST_NOTIFICATIONS
                    ) == PackageManager.PERMISSION_GRANTED
                ) {
                    manager.notify(
                        task.id.toInt(),
                        buildNotification(context, task.id, task.title, task.notes, task.priority)
                    )
                }

                // Schedule the next repeat until the task is marked done.
                val next = ReminderScheduler.respectQuietHours(
                    System.currentTimeMillis() + task.repeatMinutes * 60_000L
                )
                ReminderScheduler.schedule(context, task.id, next)
            } finally {
                pending.finish()
            }
        }
    }

    private fun buildNotification(
        context: Context,
        id: Long,
        title: String,
        notes: String,
        priority: Int
    ): android.app.Notification {
        val openApp = PendingIntent.getActivity(
            context,
            id.toInt(),
            Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val doneIntent = PendingIntent.getBroadcast(
            context,
            -id.toInt() - 1,
            Intent(context, DoneReceiver::class.java).putExtra(ReminderScheduler.EXTRA_TASK_ID, id),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val snoozeIntent = PendingIntent.getBroadcast(
            context,
            -id.toInt() - 100_000,
            Intent(context, SnoozeReceiver::class.java).putExtra(ReminderScheduler.EXTRA_TASK_ID, id),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val label = when (priority) {
            0 -> "High priority"
            1 -> "Medium priority"
            else -> "Low priority"
        }
        val accentColor = when (priority) {
            0 -> 0xFFEF4444.toInt()
            1 -> 0xFFF59E0B.toInt()
            else -> 0xFF4F46E5.toInt()
        }
        val body = if (notes.isNotBlank()) "$label · $notes" else "$label · tap to open"

        return NotificationCompat.Builder(context, ReminderApp.CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setColor(accentColor)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setDefaults(NotificationCompat.DEFAULT_ALL)
            .setAutoCancel(false)
            .setOngoing(priority == 0)
            .setContentIntent(openApp)
            .addAction(android.R.drawable.checkbox_on_background, "Mark done", doneIntent)
            .addAction(android.R.drawable.ic_menu_recent_history, "Snooze 30m", snoozeIntent)
            .build()
    }
}
