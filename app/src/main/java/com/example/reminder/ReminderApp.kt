package com.example.reminder

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Application
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.example.reminder.work.RolloverWorker
import java.util.concurrent.TimeUnit

class ReminderApp : Application() {
    override fun onCreate() {
        super.onCreate()

        val channel = NotificationChannel(
            CHANNEL_ID, "Task reminders", NotificationManager.IMPORTANCE_HIGH
        ).apply { description = "Reminders for your tasks, repeating until done" }
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)

        // Once a day, move unfinished past tasks to today.
        WorkManager.getInstance(this).enqueueUniquePeriodicWork(
            "rollover",
            ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<RolloverWorker>(1, TimeUnit.DAYS).build()
        )
    }

    companion object {
        const val CHANNEL_ID = "task_reminders"
    }
}
