package com.example.reminder

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.speech.RecognizerIntent
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.CheckCircleOutline
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.EventAvailable
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.reminder.data.TaskEntity
import com.example.reminder.ui.ProgressDashboardCard
import com.example.reminder.ui.theme.ReminderTheme
import com.example.reminder.widget.ReminderWidgetProvider
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.*

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val openNewFromWidget = intent?.getBooleanExtra(ReminderWidgetProvider.EXTRA_OPEN_NEW_TASK, false) == true
        setContent {
            ReminderTheme {
                ReminderScreen(initialOpenNew = openNewFromWidget)
            }
        }
    }
}

private val priorityNames = listOf("High", "Medium", "Low")
private val repeatOptions = listOf(30 to "30m", 60 to "1h", 120 to "2h", 240 to "4h")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReminderScreen(vm: TaskViewModel = viewModel(), initialOpenNew: Boolean = false) {
    val context = LocalContext.current
    val tasks by vm.tasks.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    var editingTask by remember { mutableStateOf<TaskEntity?>(null) }
    var voiceDraft by remember { mutableStateOf<TaskEntity?>(null) }
    var creating by remember { mutableStateOf(initialOpenNew) }
    var tab by remember { mutableIntStateOf(0) }

    val voiceLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val spoken = result.data
                ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
                ?.firstOrNull()
            if (!spoken.isNullOrBlank()) {
                voiceDraft = VoiceTaskParser.parse(spoken)
            }
        }
    }

    val startVoiceInput: () -> Unit = {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_PROMPT, "Say e.g. \"Pay rent tomorrow at 9 am high priority\"")
        }
        try {
            voiceLauncher.launch(intent)
        } catch (_: Exception) {
            scope.launch {
                snackbarHostState.showSnackbar("Voice input is unavailable on this device")
            }
        }
    }

    var hasNotifPermission by remember {
        mutableStateOf(
            Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(
                context, Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        )
    }
    var canExactAlarm by remember {
        mutableStateOf(ReminderScheduler.canScheduleExactAlarms(context))
    }

    val notifPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted -> hasNotifPermission = granted }

    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= 33 && !hasNotifPermission) {
            notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        canExactAlarm = ReminderScheduler.canScheduleExactAlarms(context)
    }

    val openCount = tasks.count { !it.done }
    val highCount = tasks.count { !it.done && it.priority == 0 }
    val doneCount = tasks.count { it.done }

    val onDeleteWithUndo: (TaskEntity) -> Unit = { task ->
        vm.delete(task)
        scope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            val result = snackbarHostState.showSnackbar(
                message = "Deleted \"${task.title}\"",
                actionLabel = "Undo",
                duration = SnackbarDuration.Short
            )
            if (result == SnackbarResult.ActionPerformed) {
                vm.restore(task)
            }
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("Reminders", fontWeight = FontWeight.SemiBold)
                        val subtitle = when {
                            openCount == 0 -> "All caught up"
                            highCount > 0 -> "$openCount pending · $highCount high priority"
                            else -> "$openCount pending"
                        }
                        Text(
                            subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                actions = {
                    if (doneCount > 0) {
                        TextButton(onClick = { vm.clearCompleted() }) {
                            Text("Clear done")
                        }
                    }
                }
            )
        },
        floatingActionButton = {
            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                SmallFloatingActionButton(
                    onClick = startVoiceInput,
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                ) {
                    Icon(Icons.Rounded.Mic, contentDescription = "Voice add task")
                }
                ExtendedFloatingActionButton(
                    onClick = { creating = true },
                    icon = { Icon(Icons.Rounded.Add, contentDescription = null) },
                    text = { Text("New task") }
                )
            }
        }
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            if (!hasNotifPermission && Build.VERSION.SDK_INT >= 33) {
                PermissionBanner(
                    text = "Notifications are disabled. Enable them so reminders can alert you.",
                    buttonLabel = "Allow",
                    onClick = { notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS) }
                )
            } else if (!canExactAlarm && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                PermissionBanner(
                    text = "Exact alarms are off. Enable them for on-time reminders.",
                    buttonLabel = "Settings",
                    onClick = {
                        context.startActivity(
                            Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM).apply {
                                data = Uri.parse("package:${context.packageName}")
                            }
                        )
                    }
                )
            }

            TabRow(selectedTabIndex = tab) {
                Tab(
                    selected = tab == 0,
                    onClick = { tab = 0 },
                    text = { Text("Focus") },
                    icon = { Icon(Icons.Rounded.Checklist, contentDescription = null) }
                )
                Tab(
                    selected = tab == 1,
                    onClick = { tab = 1 },
                    text = { Text("Calendar") },
                    icon = { Icon(Icons.Rounded.CalendarMonth, contentDescription = null) }
                )
            }

            if (tab == 0) {
                FocusList(
                    tasks = tasks,
                    onToggle = { vm.toggleDone(it) },
                    onEdit = { editingTask = it },
                    onDelete = onDeleteWithUndo
                )
            } else {
                CalendarList(
                    tasks = tasks,
                    onToggle = { vm.toggleDone(it) },
                    onEdit = { editingTask = it },
                    onDelete = onDeleteWithUndo
                )
            }
        }
    }

    if (creating) {
        TaskEditor(
            initial = null,
            onDismiss = { creating = false },
            onSave = { vm.save(it); creating = false }
        )
    }
    voiceDraft?.let { draft ->
        TaskEditor(
            initial = draft,
            onDismiss = { voiceDraft = null },
            onSave = { vm.save(it); voiceDraft = null }
        )
    }
    editingTask?.let { t ->
        TaskEditor(
            initial = t,
            onDismiss = { editingTask = null },
            onSave = { vm.save(it); editingTask = null }
        )
    }
}

@Composable
private fun PermissionBanner(text: String, buttonLabel: String, onClick: () -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.secondaryContainer,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp),
        shape = RoundedCornerShape(12.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                Icons.Rounded.NotificationsActive,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSecondaryContainer
            )
            Spacer(Modifier.width(10.dp))
            Text(
                text,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.weight(1f)
            )
            TextButton(onClick = onClick) { Text(buttonLabel) }
        }
    }
}

@Composable
fun FocusList(
    tasks: List<TaskEntity>,
    onToggle: (TaskEntity) -> Unit,
    onEdit: (TaskEntity) -> Unit,
    onDelete: (TaskEntity) -> Unit
) {
    val open = tasks.filter { !it.done }
    val done = tasks.filter { it.done }

    if (tasks.isEmpty()) {
        EmptyState(
            icon = Icons.Rounded.CheckCircleOutline,
            title = "Nothing pending",
            subtitle = "Tap \"New task\" to schedule a repeating reminder."
        )
        return
    }

    LazyColumn(
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 140.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item(key = "dashboard") {
            ProgressDashboardCard(tasks = tasks)
        }
        items(open, key = { it.id }) { t ->
            TaskCard(t, onToggle, onEdit, onDelete)
        }
        if (done.isNotEmpty()) {
            item {
                Text(
                    "Completed (${done.size})",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 12.dp, bottom = 2.dp)
                )
            }
            items(done, key = { it.id }) { t ->
                TaskCard(t, onToggle, onEdit, onDelete)
            }
        }
    }
}

@Composable
fun TaskCard(
    t: TaskEntity,
    onToggle: (TaskEntity) -> Unit,
    onEdit: (TaskEntity) -> Unit,
    onDelete: (TaskEntity) -> Unit
) {
    val fmt = remember { SimpleDateFormat("EEE, d MMM · HH:mm", Locale.getDefault()) }
    val now = System.currentTimeMillis()
    val isOverdue = !t.done && t.dueAt < now

    val priorityColor = when (t.priority) {
        0 -> MaterialTheme.colorScheme.error
        1 -> MaterialTheme.colorScheme.tertiary
        else -> MaterialTheme.colorScheme.primary
    }

    val repeatLabel = formatRepeat(t.repeatMinutes)

    ElevatedCard(
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (t.done) 0.6f else 1f)
            .clickable { onEdit(t) },
        shape = RoundedCornerShape(16.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .width(5.dp)
                    .fillMaxHeight()
                    .background(if (t.done) MaterialTheme.colorScheme.outlineVariant else priorityColor)
            )
            Checkbox(
                checked = t.done,
                onCheckedChange = { onToggle(t) },
                modifier = Modifier.padding(start = 6.dp)
            )
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(vertical = 12.dp, horizontal = 4.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        t.title,
                        style = MaterialTheme.typography.titleMedium,
                        textDecoration = if (t.done) TextDecoration.LineThrough else TextDecoration.None,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (isOverdue) {
                        Surface(
                            color = MaterialTheme.colorScheme.errorContainer,
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Text(
                                "Overdue",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
                if (t.notes.isNotBlank()) {
                    Text(
                        t.notes,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        priorityNames.getOrElse(t.priority) { "Medium" },
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = priorityColor
                    )
                    Text("·", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        fmt.format(Date(t.dueAt)),
                        style = MaterialTheme.typography.bodySmall,
                        color = if (isOverdue) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text("·", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        "every $repeatLabel",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            IconButton(onClick = { onDelete(t) }) {
                Icon(
                    Icons.Outlined.Delete,
                    contentDescription = "Delete task",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TaskEditor(initial: TaskEntity?, onDismiss: () -> Unit, onSave: (TaskEntity) -> Unit) {
    var title by remember { mutableStateOf(initial?.title ?: "") }
    var notes by remember { mutableStateOf(initial?.notes ?: "") }
    var priority by remember { mutableIntStateOf(initial?.priority ?: 1) }
    var repeatMinutes by remember { mutableIntStateOf(initial?.repeatMinutes ?: 120) }
    var dueAt by remember {
        mutableLongStateOf(initial?.dueAt ?: (System.currentTimeMillis() + 2 * 3_600_000L))
    }

    var showDatePicker by remember { mutableStateOf(false) }
    var showTimePicker by remember { mutableStateOf(false) }

    val dateFmt = remember { SimpleDateFormat("EEE, d MMM yyyy", Locale.getDefault()) }
    val timeFmt = remember { SimpleDateFormat("HH:mm", Locale.getDefault()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null || initial.id == 0L) "New task" else "Edit task") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("What to do") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Notes (optional)") },
                    maxLines = 3,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    modifier = Modifier.fillMaxWidth()
                )

                Text("Priority", style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    priorityNames.forEachIndexed { i, name ->
                        FilterChip(
                            selected = priority == i,
                            onClick = { priority = i },
                            label = { Text(name) }
                        )
                    }
                }

                Text("Repeat every", style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    repeatOptions.forEach { (mins, label) ->
                        FilterChip(
                            selected = repeatMinutes == mins,
                            onClick = { repeatMinutes = mins },
                            label = { Text(label) }
                        )
                    }
                }

                Text("Due date & time", style = MaterialTheme.typography.labelLarge)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = { showDatePicker = true },
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp)
                    ) {
                        Icon(Icons.Rounded.CalendarMonth, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(dateFmt.format(Date(dueAt)), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    OutlinedButton(
                        onClick = { showTimePicker = true },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Icon(Icons.Rounded.Schedule, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(timeFmt.format(Date(dueAt)))
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    AssistChip(
                        onClick = { dueAt = System.currentTimeMillis() + 3_600_000L },
                        label = { Text("In 1h") }
                    )
                    AssistChip(
                        onClick = { dueAt += 86_400_000L },
                        label = { Text("+1 day") }
                    )
                    AssistChip(
                        onClick = {
                            dueAt = Calendar.getInstance().apply {
                                add(Calendar.DAY_OF_YEAR, 1)
                                set(Calendar.HOUR_OF_DAY, 9)
                                set(Calendar.MINUTE, 0)
                                set(Calendar.SECOND, 0)
                                set(Calendar.MILLISECOND, 0)
                            }.timeInMillis
                        },
                        label = { Text("Tom. 9am") }
                    )
                }

                Text(
                    "Quiet hours (11 PM – 7 AM) automatically shift to 7:00 AM.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            Button(
                enabled = title.isNotBlank(),
                onClick = {
                    onSave(
                        (initial ?: TaskEntity(title = "", dueAt = 0L)).copy(
                            title = title.trim(),
                            notes = notes.trim(),
                            priority = priority,
                            dueAt = dueAt,
                            repeatMinutes = repeatMinutes
                        )
                    )
                }
            ) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )

    if (showDatePicker) {
        val localCal = Calendar.getInstance().apply { timeInMillis = dueAt }
        val utcCal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            clear()
            set(localCal.get(Calendar.YEAR), localCal.get(Calendar.MONTH), localCal.get(Calendar.DAY_OF_MONTH))
        }
        val datePickerState = rememberDatePickerState(initialSelectedDateMillis = utcCal.timeInMillis)
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(onClick = {
                    datePickerState.selectedDateMillis?.let { utcMillis ->
                        val pickedUtc = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
                            timeInMillis = utcMillis
                        }
                        val updated = Calendar.getInstance().apply {
                            timeInMillis = dueAt
                            set(
                                pickedUtc.get(Calendar.YEAR),
                                pickedUtc.get(Calendar.MONTH),
                                pickedUtc.get(Calendar.DAY_OF_MONTH)
                            )
                        }
                        dueAt = updated.timeInMillis
                    }
                    showDatePicker = false
                }) { Text("OK") }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) { Text("Cancel") }
            }
        ) {
            DatePicker(state = datePickerState)
        }
    }

    if (showTimePicker) {
        val cal = Calendar.getInstance().apply { timeInMillis = dueAt }
        val timePickerState = rememberTimePickerState(
            initialHour = cal.get(Calendar.HOUR_OF_DAY),
            initialMinute = cal.get(Calendar.MINUTE),
            is24Hour = true
        )
        AlertDialog(
            onDismissRequest = { showTimePicker = false },
            title = { Text("Select time") },
            text = { TimePicker(state = timePickerState) },
            confirmButton = {
                TextButton(onClick = {
                    val updated = Calendar.getInstance().apply {
                        timeInMillis = dueAt
                        set(Calendar.HOUR_OF_DAY, timePickerState.hour)
                        set(Calendar.MINUTE, timePickerState.minute)
                        set(Calendar.SECOND, 0)
                        set(Calendar.MILLISECOND, 0)
                    }
                    dueAt = updated.timeInMillis
                    showTimePicker = false
                }) { Text("OK") }
            },
            dismissButton = {
                TextButton(onClick = { showTimePicker = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
fun CalendarList(
    tasks: List<TaskEntity>,
    onToggle: (TaskEntity) -> Unit,
    onEdit: (TaskEntity) -> Unit,
    onDelete: (TaskEntity) -> Unit
) {
    if (tasks.isEmpty()) {
        EmptyState(
            icon = Icons.Rounded.EventAvailable,
            title = "Your schedule is clear",
            subtitle = "Tasks you add will appear here grouped by day."
        )
        return
    }

    val dayFmt = remember { SimpleDateFormat("EEEE, d MMM", Locale.getDefault()) }
    val todayStart = remember { startOfDayMillis(System.currentTimeMillis()) }
    val tomorrowStart = todayStart + 86_400_000L
    val yesterdayStart = todayStart - 86_400_000L

    val byDay = tasks.groupBy { t -> startOfDayMillis(t.dueAt) }.toSortedMap()

    LazyColumn(
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        byDay.forEach { (day, list) ->
            val label = when (day) {
                todayStart -> "Today · ${dayFmt.format(Date(day))}"
                tomorrowStart -> "Tomorrow · ${dayFmt.format(Date(day))}"
                yesterdayStart -> "Yesterday · ${dayFmt.format(Date(day))}"
                else -> dayFmt.format(Date(day))
            }
            item(key = "header_$day") {
                Text(
                    label,
                    style = MaterialTheme.typography.titleSmall,
                    color = if (day == todayStart) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(top = 8.dp, bottom = 2.dp)
                )
            }
            items(list.sortedBy { it.dueAt }, key = { "cal_${it.id}" }) { t ->
                TaskCard(t, onToggle, onEdit, onDelete)
            }
        }
    }
}

@Composable
private fun EmptyState(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            icon,
            contentDescription = null,
            modifier = Modifier.size(56.dp),
            tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.7f)
        )
        Spacer(Modifier.height(14.dp))
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(4.dp))
        Text(
            subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

private fun startOfDayMillis(millis: Long): Long =
    Calendar.getInstance().apply {
        timeInMillis = millis
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis

private fun formatRepeat(minutes: Int): String = when {
    minutes < 60 -> "${minutes}m"
    minutes % 60 == 0 -> "${minutes / 60}h"
    else -> "${minutes}m"
}
