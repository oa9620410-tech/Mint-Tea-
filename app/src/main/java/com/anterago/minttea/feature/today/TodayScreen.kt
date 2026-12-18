package com.anterago.minttea.feature.today

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.anterago.minttea.AppGraph
import com.anterago.minttea.data.local.TaskEntity
import com.anterago.minttea.data.local.TaskStatus
import com.anterago.minttea.domain.Formats
import com.anterago.minttea.domain.HabitLogic
import com.anterago.minttea.feature.tasks.TaskEditorDialog
import com.anterago.minttea.ui.CategoryDot
import com.anterago.minttea.ui.EmptyText
import com.anterago.minttea.ui.MintAmber
import com.anterago.minttea.ui.MintAmberSoft
import com.anterago.minttea.ui.MintGreen
import com.anterago.minttea.ui.MintGreenSoft
import com.anterago.minttea.ui.ScreenHeader
import com.anterago.minttea.ui.SectionHeader
import com.anterago.minttea.ui.StatusChip
import com.anterago.minttea.ui.categoryColor
import com.anterago.minttea.ui.priorityColor
import com.anterago.minttea.ui.priorityLabel
import com.anterago.minttea.ui.taskTimeRange
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneId

@Composable
fun TodayScreen(
    modifier: Modifier = Modifier,
    onOpenTasks: () -> Unit,
    onOpenInbox: () -> Unit,
) {
    val context = LocalContext.current
    val repo = AppGraph.repository
    val scope = rememberCoroutineScope()
    val zone = remember { ZoneId.systemDefault() }

    val tasks by repo.observeTasks().collectAsState(initial = emptyList())
    val categories by repo.observeCategories().collectAsState(initial = emptyList())
    val habits by repo.observeHabits().collectAsState(initial = emptyList())
    val logs by repo.observeHabitLogs().collectAsState(initial = emptyList())
    val ideas by repo.observeIdeas().collectAsState(initial = emptyList())

    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = System.currentTimeMillis()
            delay(30_000)
        }
    }
    val today = Formats.toLocalDate(now, zone)
    val dayStart = today.atStartOfDay(zone).toInstant().toEpochMilli()
    val dayEnd = today.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()

    val todays = tasks
        .filter { it.startAt != null && it.startAt >= dayStart && it.startAt < dayEnd }
        .sortedBy { it.startAt }
    val doneCount = todays.count { it.status == TaskStatus.DONE }
    val overdue = tasks
        .filter {
            it.status != TaskStatus.DONE &&
                ((it.startAt != null && it.startAt < dayStart) || (it.dueAt != null && it.dueAt < now))
        }
        .sortedBy { it.startAt ?: it.dueAt }
    val unscheduled = tasks.filter { it.startAt == null && it.status != TaskStatus.DONE }
    val scheduledHabits = habits.filter { HabitLogic.isScheduled(it.frequency, it.daysOfWeek, today) }
    val doneHabitIds = logs.filter { it.epochDay == today.toEpochDay() }.map { it.habitId }.toSet()
    val openIdeas = ideas.count { it.convertedTaskId == null }

    var editorTask by remember { mutableStateOf<TaskEntity?>(null) }
    var showEditor by remember { mutableStateOf(false) }
    var banner by remember { mutableStateOf<String?>(null) }

    var notificationsGranted by remember {
        mutableStateOf(
            Build.VERSION.SDK_INT < 33 ||
                context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        )
    }
    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        notificationsGranted = granted
    }

    fun openEditor(task: TaskEntity?) {
        editorTask = task
        showEditor = true
    }

    fun completeTask(task: TaskEntity) {
        scope.launch {
            val next = repo.setCompleted(task.id, task.status != TaskStatus.DONE)
            if (next != null) {
                banner = "أُنشئت النسخة التالية: ${Formats.shortDateAr(Formats.toLocalDate(next.startAt ?: 0L, zone))}"
            }
        }
    }

    Column(
        modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        ScreenHeader("اليوم", Formats.dateAr(today))

        if (!notificationsGranted) {
            Card(colors = CardDefaults.cardColors(containerColor = MintAmberSoft)) {
                Row(
                    Modifier.fillMaxWidth().padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        "الإشعارات متوقفة. فعّلها لتصل تذكيرات المهام والعادات.",
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedButton(onClick = {
                        if (Build.VERSION.SDK_INT >= 33) {
                            notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }
                    }) { Text("تفعيل") }
                }
            }
        }

        if (banner != null) {
            Card(colors = CardDefaults.cardColors(containerColor = MintGreenSoft)) {
                Text(
                    banner!!,
                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = MintGreen,
                )
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Button(onClick = { openEditor(null) }, modifier = Modifier.weight(1f)) { Text("+ مهمة جديدة") }
            OutlinedButton(onClick = onOpenInbox, modifier = Modifier.weight(1f)) {
                Text(if (openIdeas > 0) "الأفكار ($openIdeas)" else "صندوق الأفكار")
            }
        }

        // ------------------------------------------------------------ مهام اليوم
        SectionHeader("مهام اليوم", trailing = if (todays.isEmpty()) null else "$doneCount / ${todays.size}")
        if (todays.isEmpty()) {
            EmptyText("لا مهام مجدولة اليوم.")
        } else {
            LinearProgressIndicator(
                progress = { if (todays.isEmpty()) 0f else doneCount.toFloat() / todays.size },
                modifier = Modifier.fillMaxWidth(),
                color = MintGreen,
                trackColor = MintGreenSoft,
            )
            todays.forEach { task -> TaskRow(task, categories, onToggle = { completeTask(task) }, onClick = { openEditor(task) }) }
        }

        if (overdue.isNotEmpty()) {
            SectionHeader("متأخرة", trailing = "${overdue.size}")
            overdue.forEach { task ->
                TaskRow(task, categories, onToggle = { completeTask(task) }, onClick = { openEditor(task) })
            }
        }

        // ------------------------------------------------------------ العادات
        if (scheduledHabits.isNotEmpty()) {
            SectionHeader("عادات اليوم", trailing = "${scheduledHabits.count { it.id in doneHabitIds }} / ${scheduledHabits.size}")
            scheduledHabits.forEach { habit ->
                val done = habit.id in doneHabitIds
                Card(Modifier.fillMaxWidth().clickable {
                    scope.launch { repo.toggleHabitDone(habit.id, today) }
                }) {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(checked = done, onCheckedChange = {
                            scope.launch { repo.toggleHabitDone(habit.id, today) }
                        })
                        Text(
                            habit.name,
                            modifier = Modifier.weight(1f),
                            textDecoration = if (done) TextDecoration.LineThrough else TextDecoration.None,
                        )
                        if (done) StatusChip("أُنجزت")
                    }
                }
            }
        }

        if (unscheduled.isNotEmpty()) {
            OutlinedButton(onClick = onOpenTasks, modifier = Modifier.fillMaxWidth()) {
                Text("مهام بلا وقت: ${unscheduled.size} — عرض الكل")
            }
        }

        Spacer(Modifier.height(16.dp))
    }

    if (showEditor) {
        TaskEditorDialog(
            task = editorTask,
            categories = categories,
            initialDate = if (editorTask == null) today else null,
            onDismiss = { showEditor = false; editorTask = null },
            onSaved = { showEditor = false; editorTask = null },
        )
    }
}

@Composable
fun TaskRow(
    task: TaskEntity,
    categories: List<com.anterago.minttea.data.local.CategoryEntity>,
    onToggle: () -> Unit,
    onClick: () -> Unit,
) {
    val done = task.status == TaskStatus.DONE
    val category = categories.firstOrNull { it.id == task.categoryId }
    Card(Modifier.fillMaxWidth().clickable { onClick() }) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Checkbox(checked = done, onCheckedChange = { onToggle() })
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    task.title,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    textDecoration = if (done) TextDecoration.LineThrough else TextDecoration.None,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(taskTimeRange(task), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (task.recurrenceRule != null) {
                        Text("🔁", style = MaterialTheme.typography.bodySmall)
                    }
                    if (task.dueAt != null) {
                        Text(
                            "الاستحقاق ${Formats.shortDateAr(Formats.toLocalDate(task.dueAt, ZoneId.systemDefault()))}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (category != null) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            CategoryDot(categoryColor(category.colorArgb))
                            Text(category.name, style = MaterialTheme.typography.labelSmall)
                        }
                    }
                    if (task.priority != com.anterago.minttea.data.local.TaskPriority.NONE) {
                        Text(
                            priorityLabel(task.priority),
                            style = MaterialTheme.typography.labelSmall,
                            color = priorityColor(task.priority),
                        )
                    }
                }
            }
        }
    }
}
