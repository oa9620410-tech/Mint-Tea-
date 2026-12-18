package com.anterago.minttea.feature.calendar

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.anterago.minttea.AppGraph
import com.anterago.minttea.data.local.CategoryEntity
import com.anterago.minttea.data.local.TaskEntity
import com.anterago.minttea.data.local.TaskStatus
import com.anterago.minttea.domain.Formats
import com.anterago.minttea.domain.Schedule
import com.anterago.minttea.domain.ScheduleItem
import com.anterago.minttea.feature.tasks.TaskEditorDialog
import com.anterago.minttea.ui.MintAmber
import com.anterago.minttea.ui.MintAmberSoft
import com.anterago.minttea.ui.MintGreen
import com.anterago.minttea.ui.MintGreenSoft
import com.anterago.minttea.ui.ScreenHeader
import com.anterago.minttea.ui.SectionHeader
import com.anterago.minttea.ui.StatusChip
import com.anterago.minttea.ui.pickDate
import com.anterago.minttea.ui.pickTime
import com.anterago.minttea.ui.taskTimeRange
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.ZoneId

private enum class CalView(val label: String) { DAY("يوم"), WEEK("أسبوع"), MONTH("شهر") }

@Composable
fun CalendarScreen(modifier: Modifier = Modifier) {
    val repo = AppGraph.repository
    val scope = rememberCoroutineScope()
    val zone = remember { ZoneId.systemDefault() }
    val tasks by repo.observeTasks().collectAsState(initial = emptyList())
    val categories by repo.observeCategories().collectAsState(initial = emptyList())

    val today = remember { LocalDate.now() }
    var view by remember { mutableStateOf(CalView.MONTH) }
    var selectedDate by remember { mutableStateOf(today) }
    var editorTask by remember { mutableStateOf<TaskEntity?>(null) }
    var showEditor by remember { mutableStateOf(false) }
    var editorDate by remember { mutableStateOf<LocalDate?>(null) }
    var rescheduleTarget by remember { mutableStateOf<TaskEntity?>(null) }

    fun tasksOn(date: LocalDate): List<TaskEntity> =
        tasks.filter { it.startAt != null && Formats.toLocalDate(it.startAt!!, zone) == date }
            .sortedBy { it.startAt }

    fun conflictIds(list: List<TaskEntity>): Set<String> {
        val slots = list.mapNotNull { t ->
            val start = t.startAt ?: return@mapNotNull null
            val end = Schedule.endAt(start, t.plannedMinutes) ?: return@mapNotNull null
            ScheduleItem(t.id, start, end) to t
        }
        val all = slots.map { it.first }
        val ids = mutableSetOf<String>()
        slots.forEach { (slot, _) -> Schedule.findConflicts(slot, all).forEach { ids += it.id } }
        return ids
    }

    fun openEditor(task: TaskEntity?, date: LocalDate? = null) {
        editorTask = task
        editorDate = date
        showEditor = true
    }

    val weekStart = selectedDate.minusDays((selectedDate.dayOfWeek.value - 1).toLong())
    val month = YearMonth.from(selectedDate)

    Column(
        modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        ScreenHeader("التقويم", "يومي، أسبوعي، وشهري")

        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            OutlinedButton(onClick = {
                selectedDate = when (view) {
                    CalView.DAY -> selectedDate.minusDays(1)
                    CalView.WEEK -> selectedDate.minusDays(7)
                    CalView.MONTH -> selectedDate.minusMonths(1)
                }
            }) { Text("‹ السابق") }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    when (view) {
                        CalView.DAY -> Formats.dateAr(selectedDate)
                        CalView.WEEK -> "${Formats.shortDateAr(weekStart)} – ${Formats.shortDateAr(weekStart.plusDays(6))}"
                        CalView.MONTH -> "${Formats.monthAr(month.monthValue)} ${month.year}"
                    },
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                if (selectedDate != today) {
                    TextButton(onClick = { selectedDate = today }) { Text("اليوم") }
                }
            }
            OutlinedButton(onClick = {
                selectedDate = when (view) {
                    CalView.DAY -> selectedDate.plusDays(1)
                    CalView.WEEK -> selectedDate.plusDays(7)
                    CalView.MONTH -> selectedDate.plusMonths(1)
                }
            }) { Text("التالي ‹") }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(
                Modifier.weight(1f).horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                CalView.entries.forEach { v ->
                    FilterChip(selected = view == v, onClick = { view = v }, label = { Text(v.label) })
                }
            }
            Button(onClick = { openEditor(null, selectedDate) }) { Text("+ مهمة") }
        }

        when (view) {
            CalView.DAY -> {
                DayTasks(
                    date = selectedDate,
                    list = tasksOn(selectedDate),
                    categories = categories,
                    conflictIds = conflictIds(tasksOn(selectedDate)),
                    onToggle = { scope.launch { repo.setCompleted(it.id, it.status != TaskStatus.DONE) } },
                    onEdit = { openEditor(it) },
                    onReschedule = { rescheduleTarget = it },
                )
            }
            CalView.WEEK -> {
                for (i in 0L..6L) {
                    val date = weekStart.plusDays(i)
                    val list = tasksOn(date)
                    Card(
                        Modifier.fillMaxWidth().clickable { selectedDate = date },
                        colors = CardDefaults.cardColors(
                            containerColor = if (date == today) MintGreenSoft else MaterialTheme.colorScheme.surface,
                        ),
                    ) {
                        Column(Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(
                                    Formats.dateAr(date),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (date == today) MintGreen else MaterialTheme.colorScheme.onSurface,
                                )
                                if (list.isNotEmpty()) StatusChip("${list.size} مهمة")
                            }
                            if (list.isEmpty()) {
                                Text("لا مهام", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            } else {
                                list.forEach { t ->
                                    Row(
                                        Modifier.fillMaxWidth().clickable { openEditor(t) },
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                    ) {
                                        Text(
                                            t.title,
                                            style = MaterialTheme.typography.bodySmall,
                                            textDecoration = if (t.status == TaskStatus.DONE) TextDecoration.LineThrough else TextDecoration.None,
                                            modifier = Modifier.weight(1f),
                                        )
                                        Text(taskTimeRange(t), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                        }
                    }
                }
            }
            CalView.MONTH -> {
                MonthGrid(
                    month = month,
                    selectedDate = selectedDate,
                    today = today,
                    countOn = { tasksOn(it).size },
                    onSelect = { selectedDate = it },
                )
                SectionHeader(Formats.dateAr(selectedDate))
                DayTasks(
                    date = selectedDate,
                    list = tasksOn(selectedDate),
                    categories = categories,
                    conflictIds = conflictIds(tasksOn(selectedDate)),
                    onToggle = { scope.launch { repo.setCompleted(it.id, it.status != TaskStatus.DONE) } },
                    onEdit = { openEditor(it) },
                    onReschedule = { rescheduleTarget = it },
                )
            }
        }
    }

    if (showEditor) {
        TaskEditorDialog(
            task = editorTask,
            categories = categories,
            initialDate = if (editorTask == null) editorDate else null,
            onDismiss = { showEditor = false; editorTask = null },
            onSaved = { showEditor = false; editorTask = null },
        )
    }

    rescheduleTarget?.let { task ->
        RescheduleDialog(
            task = task,
            onDismiss = { rescheduleTarget = null },
            onConfirm = { slot ->
                scope.launch {
                    repo.rescheduleTask(task.id, slot)
                    rescheduleTarget = null
                }
            },
        )
    }
}

@Composable
private fun MonthGrid(
    month: YearMonth,
    selectedDate: LocalDate,
    today: LocalDate,
    countOn: (LocalDate) -> Int,
    onSelect: (LocalDate) -> Unit,
) {
    val first = month.atDay(1)
    val gridStart = first.minusDays((first.dayOfWeek.value - 1).toLong())
    val weekDays = listOf("اثن", "ثلا", "أرب", "خمي", "جمع", "سبت", "أحد")
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(Modifier.fillMaxWidth()) {
            weekDays.forEach { d ->
                Text(
                    d,
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                )
            }
        }
        for (row in 0 until 6) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                for (col in 0 until 7) {
                    val date = gridStart.plusDays((row * 7 + col).toLong())
                    val inMonth = date.month == month.month
                    val count = countOn(date)
                    val selected = date == selectedDate
                    Column(
                        Modifier
                            .weight(1f)
                            .background(
                                when {
                                    selected -> MintGreen
                                    date == today -> MintGreenSoft
                                    else -> Color.Transparent
                                },
                                RoundedCornerShape(8.dp),
                            )
                            .clickable { onSelect(date) }
                            .padding(vertical = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            "${date.dayOfMonth}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = when {
                                selected -> Color.White
                                inMonth -> MaterialTheme.colorScheme.onSurface
                                else -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                            },
                        )
                        Box(
                            Modifier
                                .size(5.dp)
                                .background(
                                    when {
                                        count > 0 && selected -> Color.White
                                        count > 0 -> MintGreen
                                        else -> Color.Transparent
                                    },
                                    CircleShape,
                                )
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DayTasks(
    date: LocalDate,
    list: List<TaskEntity>,
    categories: List<CategoryEntity>,
    conflictIds: Set<String>,
    onToggle: (TaskEntity) -> Unit,
    onEdit: (TaskEntity) -> Unit,
    onReschedule: (TaskEntity) -> Unit,
) {
    if (list.isEmpty()) {
        Text(
            "لا مهام في هذا اليوم. اضغط «+ مهمة» لإضافة مهمة.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(vertical = 8.dp),
        )
        return
    }
    if (conflictIds.isNotEmpty()) {
        Card(colors = CardDefaults.cardColors(containerColor = MintAmberSoft)) {
            Text(
                "يوجد تعارض في المواعيد في هذا اليوم. راجع المهام المعلّمة.",
                modifier = Modifier.fillMaxWidth().padding(10.dp),
                style = MaterialTheme.typography.bodySmall,
                color = MintAmber,
            )
        }
    }
    list.forEach { task ->
        val done = task.status == TaskStatus.DONE
        val category = categories.firstOrNull { it.id == task.categoryId }
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.fillMaxWidth().padding(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = done, onCheckedChange = { onToggle(task) })
                    Column(Modifier.weight(1f).clickable { onEdit(task) }) {
                        Text(
                            task.title,
                            fontWeight = FontWeight.Medium,
                            textDecoration = if (done) TextDecoration.LineThrough else TextDecoration.None,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(taskTimeRange(task), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            if (task.recurrenceRule != null) Text("🔁", style = MaterialTheme.typography.bodySmall)
                            if (category != null) {
                                Text(category.name, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                    if (task.id in conflictIds) {
                        StatusChip("تعارض", MintAmber, MintAmberSoft)
                    }
                }
                if (task.startAt != null && task.plannedMinutes != null && task.plannedMinutes > 0) {
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        TextButton(onClick = { onEdit(task) }) { Text("تعديل") }
                        TextButton(onClick = { onReschedule(task) }) { Text("إعادة جدولة") }
                    }
                }
            }
        }
    }
}

@Composable
private fun RescheduleDialog(
    task: TaskEntity,
    onDismiss: () -> Unit,
    onConfirm: (Long) -> Unit,
) {
    val repo = AppGraph.repository
    val zone = remember { ZoneId.systemDefault() }
    var suggestions by remember { mutableStateOf<List<Long>?>(null) }
    LaunchedEffect(task.id) {
        val start = task.startAt
        val minutes = task.plannedMinutes
        suggestions = if (start != null && minutes != null && minutes > 0) {
            repo.suggestReschedule(task.id, start, minutes, 3)
        } else emptyList()
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("إعادة جدولة «${task.title}»") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("الموعد الحالي: ${taskTimeRange(task)}", style = MaterialTheme.typography.bodySmall)
                Text("اختر وقتًا بديلًا متاحًا. لن يتغير الموعد قبل تأكيدك.", style = MaterialTheme.typography.bodySmall)
                val list = suggestions
                when {
                    list == null -> Text("جارٍ البحث عن أوقات متاحة…", style = MaterialTheme.typography.bodySmall)
                    list.isEmpty() -> Text("لا توجد أوقات بديلة متاحة خلال أسبوعين. عدّل الوقت يدويًا من «تعديل».", style = MaterialTheme.typography.bodySmall)
                    else -> list.forEach { slot ->
                        val dt = Formats.toLocalDateTime(slot, zone)
                        val end = slot + (task.plannedMinutes ?: 0) * 60_000L
                        OutlinedButton(onClick = { onConfirm(slot) }, modifier = Modifier.fillMaxWidth()) {
                            Text(
                                "${Formats.dateAr(dt.toLocalDate())} — " +
                                    "${Formats.timeAr(dt.toLocalTime())} – " +
                                    Formats.timeAr(Formats.toLocalDateTime(end, zone).toLocalTime()),
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("إلغاء") }
        },
    )
}
