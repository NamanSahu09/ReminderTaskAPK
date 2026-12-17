package com.example.reminder

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.reminder.data.AppDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** Alarms are cleared on reboot, so re-arm every unfinished task. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val tasks = AppDatabase.get(context).taskDao().observeAll().first()
                tasks.filter { !it.done }.forEach {
                    ReminderScheduler.schedule(
                        context, it.id, ReminderScheduler.respectQuietHours(maxOf(it.dueAt, System.currentTimeMillis() + 1000))
                    )
                }
            } finally {
                pending.finish()
            }
        }
    }
}
