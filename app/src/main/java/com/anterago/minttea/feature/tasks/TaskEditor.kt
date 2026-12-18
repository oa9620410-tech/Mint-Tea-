package com.anterago.minttea.feature.tasks

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.anterago.minttea.AppGraph
import com.anterago.minttea.data.MintRepository
import com.anterago.minttea.data.TaskDraft
import com.anterago.minttea.data.local.CategoryEntity
import com.anterago.minttea.data.local.TaskEntity
import com.anterago.minttea.data.local.TaskPriority
import com.anterago.minttea.domain.Formats
import com.anterago.minttea.domain.RecurFreq
import com.anterago.minttea.domain.RecurrenceRule
import com.anterago.minttea.domain.Schedule
import com.anterago.minttea.ui.CategoryDot
import com.anterago.minttea.ui.ErrorText
import com.anterago.minttea.ui.MintAmber
import com.anterago.minttea.ui.MintGreen
import com.anterago.minttea.ui.MintRed
import com.anterago.minttea.ui.StatusChip
import com.anterago.minttea.ui.categoryColor
import com.anterago.minttea.ui.pickDate
import com.anterago.minttea.ui.pickTime
import com.anterago.minttea.ui.priorityLabel
import com.anterago.minttea.ui.taskTimeRange
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

private enum class RecChoice { NONE, DAILY, WEEKLY, MONTHLY }

/**
 * محرر مهمة كامل: تصنيف، أولوية، بداية ومدة ونهاية تلقائية، موعد نهائي مستقل،
 * تكرار، وقت فعلي، وكشف التعارض مع اقتراح أوقات بديلة بموافقة المستخدم.
 */
@Composable
fun TaskEditorDialog(
    task: TaskEntity?,
    categories: List<CategoryEntity>,
    ideaId: String? = null,
    initialTitle: String = "",
    initialNotes: String = "",
    initialDate: LocalDate? = null,
    onDismiss: () -> Unit,
    onSaved: (TaskEntity) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val repo = AppGraph.repository
    val zone = remember { ZoneId.systemDefault() }

    var title by remember(task?.id, ideaId) { mutableStateOf(task?.title ?: initialTitle) }
    var notes by remember(task?.id, ideaId) { mutableStateOf(task?.notes ?: initialNotes) }
    var priority by remember(task?.id) { mutableStateOf(task?.priority ?: TaskPriority.NONE) }
    var categoryId by remember(task?.id) { mutableStateOf(task?.categoryId) }

    var startDate by remember(task?.id, ideaId) {
        mutableStateOf(
            task?.startAt?.let { Formats.toLocalDate(it, zone) }
                ?: if (task == null) initialDate else null
        )
    }
    var startTime by remember(task?.id, ideaId) {
        mutableStateOf(
            task?.startAt?.let { Formats.toLocalDateTime(it, zone).toLocalTime() }
                ?: if (task == null && initialDate != null) LocalTime.of(9, 0) else null
        )
    }
    var dueDate by remember(task?.id) {
        mutableStateOf(task?.dueAt?.let { Formats.toLocalDate(it, zone) })
    }
    var dueTime by remember(task?.id) {
        mutableStateOf(task?.dueAt?.let { Formats.toLocalDateTime(it, zone).toLocalTime() })
    }
    var durationText by remember(task?.id) { mutableStateOf(task?.plannedMinutes?.toString() ?: "") }
    var actualSeconds by remember(task?.id) { mutableStateOf(task?.actualSeconds ?: 0L) }

    val initialRule = remember(task?.id) { RecurrenceRule.parse(task?.recurrenceRule) }
    var recChoice by remember(task?.id) {
        mutableStateOf(
            when (initialRule?.freq) {
                RecurFreq.DAILY -> RecChoice.DAILY
                RecurFreq.WEEKLY -> RecChoice.WEEKLY
                RecurFreq.MONTHLY -> RecChoice.MONTHLY
                null -> RecChoice.NONE
            }
        )
    }
    var recInterval by remember(task?.id) { mutableStateOf(initialRule?.interval?.toString() ?: "1") }
    var recDays by remember(task?.id) {
        mutableStateOf(
            initialRule?.byDay?.ifEmpty {
                task?.startAt?.let { setOf(Formats.toLocalDate(it, zone).dayOfWeek) } ?: emptySet()
            } ?: emptySet()
        )
    }

    var error by remember { mutableStateOf<String?>(null) }
    var info by remember { mutableStateOf<String?>(null) }
    var showCategoryDialog by remember { mutableStateOf(false) }
    var newCategoryName by remember { mutableStateOf("") }
    var conflictTasks by remember { mutableStateOf<List<TaskEntity>>(emptyList()) }
    var suggestions by remember { mutableStateOf<List<Long>>(emptyList()) }
    var showConflictPanel by remember { mutableStateOf(false) }

    val plannedMinutes: Int? = durationText.trim().toIntOrNull()?.takeIf { it > 0 }
    val startAt: Long? = if (startDate != null && startTime != null) {
        startDate!!.atTime(startTime!!).atZone(zone).toInstant().toEpochMilli()
    } else null
    val dueAt: Long? = if (dueDate != null && dueTime != null) {
        dueDate!!.atTime(dueTime!!).atZone(zone).toInstant().toEpochMilli()
    } else null
    val endAt = Schedule.endAt(startAt, plannedMinutes)

    fun persist(draft: TaskDraft, overrideStartAt: Long? = null) {
        scope.launch {
            try {
                val finalDraft = if (overrideStartAt != null) draft.copy(startAt = overrideStartAt) else draft
                val saved = when {
                    task != null -> repo.updateTask(task.id, finalDraft)
                    ideaId != null -> repo.convertIdeaToTask(ideaId, finalDraft)
                    else -> repo.createTask(finalDraft)
                }
                if (saved != null) onSaved(saved) else error = "تعذّر الحفظ"
            } catch (e: Exception) {
                error = e.message ?: "تعذّر الحفظ"
            }
        }
    }

    fun buildDraft(): TaskDraft? {
        val cleanTitle = title.trim()
        if (cleanTitle.isEmpty()) {
            error = "عنوان المهمة مطلوب"
            return null
        }
        if (durationText.isNotBlank() && (durationText.trim().toIntOrNull() == null || durationText.trim().toInt() < 0)) {
            error = "المدة يجب أن تكون رقمًا صحيحًا (دقائق)"
            return null
        }
        val hasStart = startDate != null && startTime != null
        if ((startDate == null) != (startTime == null)) {
            error = "اختر تاريخ ووقت البداية معًا"
            return null
        }
        val rule = when (recChoice) {
            RecChoice.NONE -> null
            else -> {
                if (!hasStart) {
                    error = "المهمة المتكررة تحتاج تاريخ ووقت بداية"
                    return null
                }
                val freq = when (recChoice) {
                    RecChoice.DAILY -> RecurFreq.DAILY
                    RecChoice.WEEKLY -> RecurFreq.WEEKLY
                    else -> RecurFreq.MONTHLY
                }
                val interval = (recInterval.trim().toIntOrNull() ?: 1).coerceIn(1, 999)
                val days = if (freq == RecurFreq.WEEKLY) {
                    if (recDays.isEmpty()) setOf(startDate!!.dayOfWeek) else recDays
                } else emptySet()
                RecurrenceRule(freq, interval, days).toRuleString()
            }
        }
        error = null
        return TaskDraft(
            title = cleanTitle,
            notes = notes,
            priority = priority,
            categoryId = categoryId,
            startAt = startAt,
            plannedMinutes = plannedMinutes,
            dueAt = dueAt,
            recurrenceRule = rule,
        )
    }

    fun trySave() {
        val draft = buildDraft() ?: return
        scope.launch {
            val conflicts = repo.findConflicts(task?.id, draft.startAt, draft.plannedMinutes)
            if (conflicts.isNotEmpty() && draft.startAt != null && draft.plannedMinutes != null) {
                conflictTasks = conflicts
                suggestions = repo.suggestReschedule(task?.id, draft.startAt, draft.plannedMinutes, 3)
                showConflictPanel = true
            } else {
                persist(draft)
            }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(Modifier.fillMaxSize()) {
            Column(
                Modifier
                    .fillMaxSize()
                    .imePadding()
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = onDismiss) { Text("إلغاء") }
                    Text(
                        if (task == null) "مهمة جديدة" else "تعديل المهمة",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f),
                    )
                    Button(onClick = { trySave() }) { Text("حفظ") }
                }

                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("عنوان المهمة") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                )
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("ملاحظات (اختياري)") },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 2,
                )

                // ------------------------------------------------------ التصنيف
                Text("التصنيف", style = MaterialTheme.typography.titleSmall)
                Row(
                    Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FilterChip(
                        selected = categoryId == null,
                        onClick = { categoryId = null },
                        label = { Text("بلا تصنيف") },
                    )
                    categories.forEach { cat ->
                        FilterChip(
                            selected = categoryId == cat.id,
                            onClick = { categoryId = if (categoryId == cat.id) null else cat.id },
                            label = { Text(cat.name) },
                            leadingIcon = { CategoryDot(categoryColor(cat.colorArgb)) },
                        )
                    }
                    FilterChip(
                        selected = false,
                        onClick = { showCategoryDialog = true },
                        label = { Text("+ تصنيف") },
                    )
                }

                // ------------------------------------------------------ الأولوية
                Text("الأولوية", style = MaterialTheme.typography.titleSmall)
                Row(
                    Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    TaskPriority.entries.forEach { p ->
                        FilterChip(
                            selected = priority == p,
                            onClick = { priority = p },
                            label = { Text(priorityLabel(p)) },
                        )
                    }
                }

                HorizontalDivider()

                // ------------------------------------------- البداية والمدة والنهاية
                Text("الجدولة", style = MaterialTheme.typography.titleSmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = {
                            pickDate(context, startDate ?: LocalDate.now()) { d ->
                                startDate = d
                                if (startTime == null) startTime = LocalTime.of(9, 0)
                            }
                        },
                        modifier = Modifier.weight(1f),
                    ) { Text(startDate?.let { Formats.shortDateAr(it) } ?: "تاريخ البداية") }
                    OutlinedButton(
                        onClick = {
                            pickTime(context, startTime ?: LocalTime.of(9, 0)) { t -> startTime = t }
                        },
                        modifier = Modifier.weight(1f),
                    ) { Text(startTime?.let { Formats.timeAr(it) } ?: "وقت البداية") }
                }
                if (startDate != null || startTime != null) {
                    TextButton(onClick = { startDate = null; startTime = null }) { Text("إزالة وقت البداية") }
                }
                OutlinedTextField(
                    value = durationText,
                    onValueChange = { durationText = it.filter { ch -> ch.isDigit() }.take(4) },
                    label = { Text("المدة المتوقعة (دقائق)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                )
                Row(
                    Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    listOf(15, 30, 45, 60, 90, 120).forEach { m ->
                        FilterChip(
                            selected = durationText == m.toString(),
                            onClick = { durationText = m.toString() },
                            label = { Text("$m د") },
                        )
                    }
                }
                if (endAt != null) {
                    Text(
                        "وقت النهاية: ${Formats.timeAr(Formats.toLocalDateTime(endAt, zone).toLocalTime())}" +
                            " (${Formats.shortDateAr(Formats.toLocalDate(endAt, zone))})",
                        style = MaterialTheme.typography.bodySmall,
                        color = MintGreen,
                    )
                } else if (startAt != null) {
                    Text("أدخل المدة لحساب وقت النهاية تلقائيًا.", style = MaterialTheme.typography.bodySmall)
                }

                // --------------------------------------------------- الموعد النهائي
                Text("الموعد النهائي (مستقل عن البداية)", style = MaterialTheme.typography.titleSmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = {
                            pickDate(context, dueDate ?: LocalDate.now()) { d ->
                                dueDate = d
                                if (dueTime == null) dueTime = LocalTime.of(18, 0)
                            }
                        },
                        modifier = Modifier.weight(1f),
                    ) { Text(dueDate?.let { Formats.shortDateAr(it) } ?: "تاريخ الاستحقاق") }
                    OutlinedButton(
                        onClick = {
                            pickTime(context, dueTime ?: LocalTime.of(18, 0)) { t -> dueTime = t }
                        },
                        modifier = Modifier.weight(1f),
                    ) { Text(dueTime?.let { Formats.timeAr(it) } ?: "وقت الاستحقاق") }
                }
                if (dueDate != null || dueTime != null) {
                    TextButton(onClick = { dueDate = null; dueTime = null }) { Text("إزالة الموعد النهائي") }
                }

                HorizontalDivider()

                // -------------------------------------------------------- التكرار
                Text("التكرار", style = MaterialTheme.typography.titleSmall)
                Row(
                    Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    listOf(
                        RecChoice.NONE to "بلا تكرار",
                        RecChoice.DAILY to "يومي",
                        RecChoice.WEEKLY to "أسبوعي",
                        RecChoice.MONTHLY to "شهري",
                    ).forEach { (choice, label) ->
                        FilterChip(
                            selected = recChoice == choice,
                            onClick = { recChoice = choice },
                            label = { Text(label) },
                        )
                    }
                }
                if (recChoice != RecChoice.NONE) {
                    OutlinedTextField(
                        value = recInterval,
                        onValueChange = { recInterval = it.filter { ch -> ch.isDigit() }.take(3) },
                        label = { Text("كل كم مرة؟ (1 = كل مرة)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                    )
                    if (recChoice == RecChoice.WEEKLY) {
                        Text("أيام التكرار", style = MaterialTheme.typography.bodySmall)
                        Row(
                            Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            DayOfWeek.entries.forEach { day ->
                                FilterChip(
                                    selected = day in recDays,
                                    onClick = {
                                        recDays = if (day in recDays) recDays - day else recDays + day
                                    },
                                    label = { Text(Formats.weekdayAr(day)) },
                                )
                            }
                        }
                    }
                    val previewRule = when (recChoice) {
                        RecChoice.DAILY -> RecurrenceRule(RecurFreq.DAILY, recInterval.toIntOrNull() ?: 1)
                        RecChoice.WEEKLY -> RecurrenceRule(
                            RecurFreq.WEEKLY,
                            recInterval.toIntOrNull() ?: 1,
                            recDays.ifEmpty { startDate?.let { setOf(it.dayOfWeek) } ?: emptySet() },
                        )
                        else -> RecurrenceRule(RecurFreq.MONTHLY, recInterval.toIntOrNull() ?: 1)
                    }
                    Text("النمط: ${previewRule.describe()}", style = MaterialTheme.typography.bodySmall, color = MintGreen)
                    Text(
                        "عند إكمال المهمة تُنشأ النسخة التالية تلقائيًا.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }

                // ------------------------------------------------- الوقت الفعلي
                if (task != null) {
                    HorizontalDivider()
                    Text("الوقت الفعلي المستغرق", style = MaterialTheme.typography.titleSmall)
                    Text(
                        Formats.durationAr((actualSeconds / 60).toInt()) +
                            if (actualSeconds % 60 != 0L) " و${actualSeconds % 60} ث" else "",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MintGreen,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(15, 30, 60).forEach { m ->
                            OutlinedButton(onClick = {
                                scope.launch {
                                    val updated = repo.addActualSeconds(task.id, m * 60L)
                                    if (updated != null) {
                                        actualSeconds = updated.actualSeconds
                                        info = "أُضيف $m دقيقة للوقت الفعلي"
                                    }
                                }
                            }) { Text("+$m د") }
                        }
                    }
                }

                ErrorText(error)
                if (info != null) {
                    Text(info!!, style = MaterialTheme.typography.bodySmall, color = MintGreen)
                }

                // ---------------------------------------------- لوحة التعارض
                if (showConflictPanel) {
                    HorizontalDivider()
                    Text(
                        "تعارض في الموعد",
                        style = MaterialTheme.typography.titleMedium,
                        color = MintAmber,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        "هذا الوقت يتقاطع مع ${conflictTasks.size} مهمة. اختر وقتًا بديلًا أو احفظ كما هو.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    conflictTasks.forEach { c ->
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            StatusChip("متعارضة", MintAmber, com.anterago.minttea.ui.MintAmberSoft)
                            Text("${c.title} — ${taskTimeRange(c)}", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    if (suggestions.isNotEmpty()) {
                        Text("أوقات بديلة مقترحة:", style = MaterialTheme.typography.bodySmall, color = MintGreen)
                        suggestions.forEach { slot ->
                            OutlinedButton(onClick = {
                                val draft = buildDraft()
                                if (draft != null) {
                                    showConflictPanel = false
                                    persist(draft, overrideStartAt = slot)
                                }
                            }) {
                                val dt = Formats.toLocalDateTime(slot, zone)
                                val slotEnd = slot + (plannedMinutes ?: 0) * 60_000L
                                Text(
                                    "${Formats.shortDateAr(dt.toLocalDate())} " +
                                        "${Formats.timeAr(dt.toLocalTime())} – " +
                                        Formats.timeAr(Formats.toLocalDateTime(slotEnd, zone).toLocalTime()),
                                )
                            }
                        }
                    } else {
                        Text("لا توجد أوقات بديلة قريبة. جرّب وقتًا آخر يدويًا.", style = MaterialTheme.typography.bodySmall)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = {
                            val draft = buildDraft()
                            if (draft != null) {
                                showConflictPanel = false
                                persist(draft)
                            }
                        }) { Text("الحفظ رغم التعارض") }
                        TextButton(onClick = { showConflictPanel = false }) { Text("إلغاء") }
                    }
                }

                Spacer(Modifier.height(24.dp))
            }
        }
    }

    if (showCategoryDialog) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { showCategoryDialog = false },
            title = { Text("تصنيف جديد") },
            text = {
                OutlinedTextField(
                    value = newCategoryName,
                    onValueChange = { newCategoryName = it },
                    label = { Text("اسم التصنيف") },
                    singleLine = true,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val name = newCategoryName.trim()
                    if (name.isNotEmpty()) {
                        scope.launch {
                            val palette = listOf(0xFF2E6B4F, 0xFF3B6EA5, 0xFF8A6D3B, 0xFFB0533C, 0xFF6B4FA0, 0xFFB26A00)
                            val color = palette[categories.size % palette.size].toLong()
                            val created = repo.createCategory(name, color)
                            categoryId = created.id
                            newCategoryName = ""
                            showCategoryDialog = false
                        }
                    }
                }) { Text("إضافة") }
            },
            dismissButton = {
                TextButton(onClick = { showCategoryDialog = false }) { Text("إلغاء") }
            },
        )
    }
}
