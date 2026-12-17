package com.example.reminder.work

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.example.reminder.ReminderScheduler
import com.example.reminder.data.AppDatabase
import com.example.reminder.widget.ReminderWidgetProvider
import java.util.Calendar

/**
 * Runs daily. Any task not finished from a previous day moves to today,
 * keeping its original time of day, so nothing silently disappears.
 */
class RolloverWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val dao = AppDatabase.get(applicationContext).taskDao()
        val startOfToday = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }.timeInMillis

        dao.overdueBefore(startOfToday).forEach { task ->
            val original = Calendar.getInstance().apply { timeInMillis = task.dueAt }
            val moved = Calendar.getInstance().apply {
                set(Calendar.HOUR_OF_DAY, original.get(Calendar.HOUR_OF_DAY))
                set(Calendar.MINUTE, original.get(Calendar.MINUTE))
                set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
            }
            val updated = task.copy(dueAt = moved.timeInMillis)
            dao.update(updated)
            ReminderScheduler.schedule(
                applicationContext,
                updated.id,
                ReminderScheduler.respectQuietHours(maxOf(updated.dueAt, System.currentTimeMillis() + 1_000L))
            )
        }
        ReminderWidgetProvider.refreshAll(applicationContext)
        return Result.success()
    }
}
