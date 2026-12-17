package com.example.reminder

import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Handles the "Snooze 30m" notification action. */
class SnoozeReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val taskId = intent.getLongExtra(ReminderScheduler.EXTRA_TASK_ID, -1L)
        if (taskId == -1L) return

        context.getSystemService(NotificationManager::class.java).cancel(taskId.toInt())
        val snoozedAt = ReminderScheduler.respectQuietHours(
            System.currentTimeMillis() + 30 * 60_000L
        )
        ReminderScheduler.schedule(context, taskId, snoozedAt)
    }
}
