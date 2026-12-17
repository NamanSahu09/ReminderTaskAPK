package com.example.reminder

import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.reminder.data.AppDatabase
import com.example.reminder.widget.ReminderWidgetProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Handles the "Mark done" button: stops repeats and clears the notification. */
class DoneReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val taskId = intent.getLongExtra(ReminderScheduler.EXTRA_TASK_ID, -1L)
        if (taskId == -1L) return
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val dao = AppDatabase.get(context).taskDao()
                dao.getById(taskId)?.let { dao.update(it.copy(done = true)) }
                ReminderScheduler.cancel(context, taskId)
                context.getSystemService(NotificationManager::class.java).cancel(taskId.toInt())
                ReminderWidgetProvider.refreshAll(context)
            } finally {
                pending.finish()
            }
        }
    }
}
