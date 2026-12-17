package com.example.reminder

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.reminder.data.AppDatabase
import com.example.reminder.data.TaskEntity
import com.example.reminder.widget.ReminderWidgetProvider
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class TaskViewModel(app: Application) : AndroidViewModel(app) {

    private val dao = AppDatabase.get(app).taskDao()

    val tasks: StateFlow<List<TaskEntity>> = dao.observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun save(task: TaskEntity) = viewModelScope.launch {
        val ctx = getApplication<Application>()
        val saved = if (task.id == 0L) {
            task.copy(id = dao.insert(task))
        } else {
            dao.update(task)
            task
        }
        if (saved.done) {
            ReminderScheduler.cancel(ctx, saved.id)
        } else {
            ReminderScheduler.schedule(
                ctx, saved.id, ReminderScheduler.respectQuietHours(saved.dueAt)
            )
        }
        ReminderWidgetProvider.refreshAll(ctx)
    }

    fun toggleDone(task: TaskEntity) = viewModelScope.launch {
        val ctx = getApplication<Application>()
        val updated = task.copy(done = !task.done)
        dao.update(updated)
        if (updated.done) {
            ReminderScheduler.cancel(ctx, task.id)
        } else {
            ReminderScheduler.schedule(
                ctx, task.id, ReminderScheduler.respectQuietHours(updated.dueAt)
            )
        }
        ReminderWidgetProvider.refreshAll(ctx)
    }

    fun delete(task: TaskEntity) = viewModelScope.launch {
        val ctx = getApplication<Application>()
        ReminderScheduler.cancel(ctx, task.id)
        dao.delete(task)
        ReminderWidgetProvider.refreshAll(ctx)
    }

    fun restore(task: TaskEntity) = viewModelScope.launch {
        val ctx = getApplication<Application>()
        val newId = dao.insert(task.copy(id = 0))
        if (!task.done) {
            ReminderScheduler.schedule(
                ctx, newId, ReminderScheduler.respectQuietHours(task.dueAt)
            )
        }
        ReminderWidgetProvider.refreshAll(ctx)
    }

    fun clearCompleted() = viewModelScope.launch {
        val ctx = getApplication<Application>()
        tasks.value.filter { it.done }.forEach { ReminderScheduler.cancel(ctx, it.id) }
        dao.deleteCompleted()
        ReminderWidgetProvider.refreshAll(ctx)
    }
}
