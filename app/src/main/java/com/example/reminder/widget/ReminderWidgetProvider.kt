package com.example.reminder.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.view.View
import android.widget.RemoteViews
import com.example.reminder.MainActivity
import com.example.reminder.R
import com.example.reminder.data.AppDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class ReminderWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                updateWidgets(context, appWidgetManager, appWidgetIds)
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val EXTRA_OPEN_NEW_TASK = "open_new_task"

        fun refreshAll(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, ReminderWidgetProvider::class.java))
            if (ids.isEmpty()) return
            CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
                updateWidgets(context, manager, ids)
            }
        }

        private suspend fun updateWidgets(
            context: Context,
            manager: AppWidgetManager,
            appWidgetIds: IntArray
        ) {
            val openTasks = AppDatabase.get(context).taskDao().getOpenTasks()
            val fmt = SimpleDateFormat("d MMM · HH:mm", Locale.getDefault())

            val rowIds = intArrayOf(R.id.widget_row_1, R.id.widget_row_2, R.id.widget_row_3, R.id.widget_row_4)
            val dotIds = intArrayOf(R.id.widget_dot_1, R.id.widget_dot_2, R.id.widget_dot_3, R.id.widget_dot_4)
            val titleIds = intArrayOf(R.id.widget_title_1, R.id.widget_title_2, R.id.widget_title_3, R.id.widget_title_4)
            val timeIds = intArrayOf(R.id.widget_time_1, R.id.widget_time_2, R.id.widget_time_3, R.id.widget_time_4)

            val openAppIntent = PendingIntent.getActivity(
                context,
                0,
                Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val addIntent = PendingIntent.getActivity(
                context,
                1,
                Intent(context, MainActivity::class.java)
                    .putExtra(EXTRA_OPEN_NEW_TASK, true)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            appWidgetIds.forEach { widgetId ->
                val views = RemoteViews(context.packageName, R.layout.reminder_widget)
                views.setOnClickPendingIntent(R.id.widget_root, openAppIntent)
                views.setOnClickPendingIntent(R.id.widget_add_btn, addIntent)

                val subtitle = when (openTasks.size) {
                    0 -> "All caught up"
                    1 -> "1 pending task"
                    else -> "${openTasks.size} pending tasks"
                }
                views.setTextViewText(R.id.widget_subtitle, subtitle)
                views.setViewVisibility(R.id.widget_empty, if (openTasks.isEmpty()) View.VISIBLE else View.GONE)

                for (i in 0 until 4) {
                    val task = openTasks.getOrNull(i)
                    if (task != null) {
                        views.setViewVisibility(rowIds[i], View.VISIBLE)
                        views.setTextViewText(titleIds[i], task.title)
                        views.setTextViewText(timeIds[i], fmt.format(Date(task.dueAt)))
                        val dotRes = when (task.priority) {
                            0 -> R.drawable.dot_high
                            1 -> R.drawable.dot_medium
                            else -> R.drawable.dot_low
                        }
                        views.setImageViewResource(dotIds[i], dotRes)
                        views.setOnClickPendingIntent(rowIds[i], openAppIntent)
                    } else {
                        views.setViewVisibility(rowIds[i], View.GONE)
                    }
                }

                manager.updateAppWidget(widgetId, views)
            }
        }
    }
}
