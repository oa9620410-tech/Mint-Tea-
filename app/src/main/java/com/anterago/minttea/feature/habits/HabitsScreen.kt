package com.anterago.minttea.feature.habits

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.unit.dp
import com.anterago.minttea.AppGraph
import com.anterago.minttea.data.HabitDraft
import com.anterago.minttea.data.RoutineDraft
import com.anterago.minttea.data.local.HabitEntity
import com.anterago.minttea.data.local.HabitFrequency
import com.anterago.minttea.data.local.RoutineItemEntity
import com.anterago.minttea.domain.Formats
import com.anterago.minttea.domain.HabitLogic
import com.anterago.minttea.ui.ConfirmDialog
import com.anterago.minttea.ui.EmptyText
import com.anterago.minttea.ui.ErrorText
import com.anterago.minttea.ui.MintGreen
import com.anterago.minttea.ui.MintGreenSoft
import com.anterago.minttea.ui.ScreenHeader
import com.anterago.minttea.ui.SectionHeader
import com.anterago.minttea.ui.pickTime
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime

fun daysMaskLabel(mask: Int): String =
    if (mask and HabitLogic.ALL_DAYS_MASK == HabitLogic.ALL_DAYS_MASK) "كل الأيام"
    else DayOfWeek.entries.filter { mask and HabitLogic.dayBit(it) != 0 }
        .joinToString("، ") { Formats.weekdayAr(it) }

@Composable
fun HabitsScreen(modifier: Modifier = Modifier) {
    val repo = AppGraph.repository
    val scope = rememberCoroutineScope()
    val habits by repo.observeHabits().collectAsState(initial = emptyList())
    val logs by repo.observeHabitLogs().collectAsState(initial = emptyList())
    val routine by repo.observeRoutineItems().collectAsState(initial = emptyList())
    val today = remember { LocalDate.now() }
    val logsByHabit = logs.groupBy { it.habitId }.mapValues { entry -> entry.value.map { it.epochDay }.toSet() }

    var section by remember { mutableStateOf(0) }
    var showHabitEditor by remember { mutableStateOf(false) }
    var editingHabit by remember { mutableStateOf<HabitEntity?>(null) }
    var deleteHabitTarget by remember { mutableStateOf<HabitEntity?>(null) }
    var showRoutineEditor by remember { mutableStateOf(false) }
    var editingRoutine by remember { mutableStateOf<RoutineItemEntity?>(null) }
    var deleteRoutineTarget by remember { mutableStateOf<RoutineItemEntity?>(null) }
    var routineInfo by remember { mutableStateOf<String?>(null) }

    Column(
        modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        ScreenHeader("العادات والروتين", "إنجاز يومي وسجل وسلاسل استمرار")

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(
                Modifier.weight(1f).horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilterChip(selected = section == 0, onClick = { section = 0 }, label = { Text("العادات") })
                FilterChip(selected = section == 1, onClick = { section = 1 }, label = { Text("الروتين اليومي") })
            }
            Button(onClick = {
                if (section == 0) {
                    editingHabit = null
                    showHabitEditor = true
                } else {
                    editingRoutine = null
                    showRoutineEditor = true
                }
            }) { Text(if (section == 0) "+ عادة" else "+ بند") }
        }

        if (section == 0) {
            if (habits.isEmpty()) {
                EmptyText("لا عادات بعد. أضف عادة وسجّل إنجازك اليومي.")
            }
            habits.forEach { habit ->
                val loggedDays = logsByHabit[habit.id] ?: emptySet()
                val scheduled: (LocalDate) -> Boolean = { d ->
                    HabitLogic.isScheduled(habit.frequency, habit.daysOfWeek, d)
                }
                val streak = HabitLogic.currentStreak(loggedDays, today, scheduled)
                val rate = HabitLogic.completionRate(loggedDays, today, 30, scheduled)
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(habit.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                            if (habit.reminderMinuteOfDay != null) {
                                Text(
                                    "⏰ ${Formats.timeAr(LocalTime.of(habit.reminderMinuteOfDay!! / 60, habit.reminderMinuteOfDay!! % 60))}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MintGreen,
                                )
                            }
                        }
                        Text(
                            if (habit.frequency == HabitFrequency.DAILY) "يوميًا" else "أسبوعيًا: ${daysMaskLabel(habit.daysOfWeek)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("🔥 $streak يوم", style = MaterialTheme.typography.bodySmall, color = MintGreen, fontWeight = FontWeight.Medium)
                            Text("إنجاز 30 يومًا: $rate٪", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Text("آخر 7 أيام", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            for (offset in 6 downTo 0) {
                                val date = today.minusDays(offset.toLong())
                                val done = date.toEpochDay() in loggedDays
                                val isScheduled = scheduled(date)
                                Box(
                                    Modifier
                                        .size(34.dp)
                                        .background(
                                            when {
                                                done -> MintGreen
                                                isScheduled -> MaterialTheme.colorScheme.surfaceVariant
                                                else -> Color.Transparent
                                            },
                                            RoundedCornerShape(8.dp),
                                        )
                                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(8.dp))
                                        .clickable(enabled = date <= today) {
                                            scope.launch { repo.toggleHabitDone(habit.id, date) }
                                        },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        "${date.dayOfMonth}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (done) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            TextButton(onClick = { editingHabit = habit; showHabitEditor = true }) { Text("تعديل") }
                            TextButton(onClick = { deleteHabitTarget = habit }) { Text("حذف") }
                        }
                    }
                }
            }
        } else {
            Text(
                "الروتين اليومي قالب ببنود وأوقات. طبّقه على اليوم لإنشاء مهام مجدولة تلقائيًا.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedButton(
                onClick = {
                    scope.launch {
                        val created = repo.applyRoutineForDate(today)
                        routineInfo = if (created > 0) "أُضيفت $created مهمة إلى يوم ${Formats.shortDateAr(today)}"
                        else "لا بنود مفعّلة اليوم، أو المهام موجودة مسبقًا."
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            ) { Text("طبّق روتين اليوم (${Formats.shortDateAr(today)})") }
            if (routineInfo != null) {
                Text(routineInfo!!, style = MaterialTheme.typography.bodySmall, color = MintGreen)
            }
            if (routine.isEmpty()) {
                EmptyText("لا بنود في الروتين بعد.")
            }
            routine.forEach { item ->
                val time = LocalTime.of(item.startMinuteOfDay / 60, item.startMinuteOfDay % 60)
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(item.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                Text(
                                    "${Formats.timeAr(time)} · ${Formats.durationAr(item.plannedMinutes)} · ${daysMaskLabel(item.daysOfWeek)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Switch(checked = item.enabled, onCheckedChange = { on ->
                                scope.launch {
                                    repo.updateRoutineItem(
                                        item.id,
                                        RoutineDraft(item.title, item.startMinuteOfDay, item.plannedMinutes, item.daysOfWeek, on),
                                    )
                                }
                            })
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            TextButton(onClick = { editingRoutine = item; showRoutineEditor = true }) { Text("تعديل") }
                            TextButton(onClick = { deleteRoutineTarget = item }) { Text("حذف") }
                        }
                    }
                }
            }
        }
    }

    if (showHabitEditor) {
        HabitEditorDialog(
            habit = editingHabit,
            onDismiss = { showHabitEditor = false; editingHabit = null },
            onSave = { draft ->
                scope.launch {
                    val target = editingHabit
                    if (target == null) repo.createHabit(draft) else repo.updateHabit(target.id, draft)
                    showHabitEditor = false
                    editingHabit = null
                }
            },
        )
    }
    deleteHabitTarget?.let { target ->
        ConfirmDialog(
            title = "حذف العادة",
            text = "هل تريد حذف «${target.name}» وسجلها؟",
            onDismiss = { deleteHabitTarget = null },
            onConfirm = {
                scope.launch { repo.deleteHabit(target.id) }
                deleteHabitTarget = null
            },
        )
    }
    if (showRoutineEditor) {
        RoutineEditorDialog(
            item = editingRoutine,
            onDismiss = { showRoutineEditor = false; editingRoutine = null },
            onSave = { draft ->
                scope.launch {
                    val target = editingRoutine
                    if (target == null) repo.createRoutineItem(draft) else repo.updateRoutineItem(target.id, draft)
                    showRoutineEditor = false
                    editingRoutine = null
                }
            },
        )
    }
    deleteRoutineTarget?.let { target ->
        ConfirmDialog(
            title = "حذف بند الروتين",
            text = "هل تريد حذف «${target.title}»؟",
            onDismiss = { deleteRoutineTarget = null },
            onConfirm = {
                scope.launch { repo.deleteRoutineItem(target.id) }
                deleteRoutineTarget = null
            },
        )
    }
}

@Composable
private fun HabitEditorDialog(
    habit: HabitEntity?,
    onDismiss: () -> Unit,
    onSave: (HabitDraft) -> Unit,
) {
    val context = LocalContext.current
    var name by remember(habit?.id) { mutableStateOf(habit?.name ?: "") }
    var notes by remember(habit?.id) { mutableStateOf(habit?.notes ?: "") }
    var frequency by remember(habit?.id) { mutableStateOf(habit?.frequency ?: HabitFrequency.DAILY) }
    var days by remember(habit?.id) {
        mutableStateOf(
            habit?.daysOfWeek?.let { mask ->
                DayOfWeek.entries.filter { mask and HabitLogic.dayBit(it) != 0 }.toSet()
            } ?: emptySet()
        )
    }
    var reminderOn by remember(habit?.id) { mutableStateOf(habit?.reminderMinuteOfDay != null) }
    var reminderTime by remember(habit?.id) {
        mutableStateOf(
            habit?.reminderMinuteOfDay?.let { LocalTime.of(it / 60, it % 60) } ?: LocalTime.of(9, 0)
        )
    }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (habit == null) "عادة جديدة" else "تعديل العادة") },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("اسم العادة") }, singleLine = true)
                OutlinedTextField(value = notes, onValueChange = { notes = it }, label = { Text("ملاحظات (اختياري)") })
                Text("التكرار", style = MaterialTheme.typography.titleSmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = frequency == HabitFrequency.DAILY, onClick = { frequency = HabitFrequency.DAILY }, label = { Text("يومي") })
                    FilterChip(selected = frequency == HabitFrequency.WEEKLY, onClick = { frequency = HabitFrequency.WEEKLY }, label = { Text("أيام محددة") })
                }
                if (frequency == HabitFrequency.WEEKLY) {
                    Row(
                        Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        DayOfWeek.entries.forEach { day ->
                            FilterChip(
                                selected = day in days,
                                onClick = { days = if (day in days) days - day else days + day },
                                label = { Text(Formats.weekdayAr(day)) },
                            )
                        }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("تذكير يومي", modifier = Modifier.weight(1f))
                    Switch(checked = reminderOn, onCheckedChange = { reminderOn = it })
                }
                if (reminderOn) {
                    OutlinedButton(onClick = {
                        pickTime(context, reminderTime) { reminderTime = it }
                    }) { Text("وقت التذكير: ${Formats.timeAr(reminderTime)}") }
                }
                ErrorText(error)
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (name.isBlank()) {
                    error = "اسم العادة مطلوب"
                } else {
                    val mask = if (frequency == HabitFrequency.DAILY) HabitLogic.ALL_DAYS_MASK
                    else HabitLogic.maskOf(days).let { if (it == 0) HabitLogic.dayBit(LocalDate.now().dayOfWeek) else it }
                    onSave(
                        HabitDraft(
                            name = name,
                            notes = notes,
                            frequency = frequency,
                            daysOfWeek = mask,
                            reminderMinuteOfDay = if (reminderOn) reminderTime.hour * 60 + reminderTime.minute else null,
                        )
                    )
                }
            }) { Text("حفظ") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("إلغاء") } },
    )
}

@Composable
private fun RoutineEditorDialog(
    item: RoutineItemEntity?,
    onDismiss: () -> Unit,
    onSave: (RoutineDraft) -> Unit,
) {
    val context = LocalContext.current
    var title by remember(item?.id) { mutableStateOf(item?.title ?: "") }
    var time by remember(item?.id) {
        mutableStateOf(item?.startMinuteOfDay?.let { LocalTime.of(it / 60, it % 60) } ?: LocalTime.of(7, 0))
    }
    var durationText by remember(item?.id) { mutableStateOf(item?.plannedMinutes?.takeIf { it > 0 }?.toString() ?: "30") }
    var days by remember(item?.id) {
        mutableStateOf(
            DayOfWeek.entries.filter { day ->
                val mask = item?.daysOfWeek ?: HabitLogic.ALL_DAYS_MASK
                mask and HabitLogic.dayBit(day) != 0
            }.toSet()
        )
    }
    var enabled by remember(item?.id) { mutableStateOf(item?.enabled ?: true) }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (item == null) "بند روتين جديد" else "تعديل بند الروتين") },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("العنوان") }, singleLine = true)
                OutlinedButton(onClick = { pickTime(context, time) { time = it } }) {
                    Text("وقت البداية: ${Formats.timeAr(time)}")
                }
                OutlinedTextField(
                    value = durationText,
                    onValueChange = { durationText = it.filter { ch -> ch.isDigit() }.take(4) },
                    label = { Text("المدة (دقائق)") },
                    singleLine = true,
                )
                Text("الأيام", style = MaterialTheme.typography.titleSmall)
                Row(
                    Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    DayOfWeek.entries.forEach { day ->
                        FilterChip(
                            selected = day in days,
                            onClick = { days = if (day in days) days - day else days + day },
                            label = { Text(Formats.weekdayAr(day)) },
                        )
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("مفعّل", modifier = Modifier.weight(1f))
                    Switch(checked = enabled, onCheckedChange = { enabled = it })
                }
                ErrorText(error)
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val mask = HabitLogic.maskOf(days)
                when {
                    title.isBlank() -> error = "العنوان مطلوب"
                    mask == 0 -> error = "اختر يومًا واحدًا على الأقل"
                    else -> onSave(
                        RoutineDraft(
                            title = title,
                            startMinuteOfDay = time.hour * 60 + time.minute,
                            plannedMinutes = durationText.toIntOrNull() ?: 30,
                            daysOfWeek = mask,
                            enabled = enabled,
                        )
                    )
                }
            }) { Text("حفظ") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("إلغاء") } },
    )
}
