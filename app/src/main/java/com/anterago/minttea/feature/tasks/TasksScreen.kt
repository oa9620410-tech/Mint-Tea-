package com.anterago.minttea.feature.tasks

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.anterago.minttea.AppGraph
import com.anterago.minttea.data.local.TaskEntity
import com.anterago.minttea.data.local.TaskStatus
import com.anterago.minttea.domain.Formats
import com.anterago.minttea.domain.RecurrenceRule
import com.anterago.minttea.ui.ConfirmDialog
import com.anterago.minttea.ui.EmptyText
import com.anterago.minttea.ui.MintGreen
import com.anterago.minttea.ui.ScreenHeader
import com.anterago.minttea.ui.SectionHeader
import com.anterago.minttea.ui.StatusChip
import com.anterago.minttea.feature.today.TaskRow
import kotlinx.coroutines.launch
import java.time.ZoneId

private enum class TaskFilter(val label: String) {
    OPEN("مفتوحة"),
    DONE("مكتملة"),
    ALL("الكل"),
}

@Composable
fun TasksScreen(modifier: Modifier = Modifier) {
    val repo = AppGraph.repository
    val scope = rememberCoroutineScope()
    val zone = remember { ZoneId.systemDefault() }
    val tasks by repo.observeTasks().collectAsState(initial = emptyList())
    val categories by repo.observeCategories().collectAsState(initial = emptyList())

    var filter by remember { mutableStateOf(TaskFilter.OPEN) }
    var editorTask by remember { mutableStateOf<TaskEntity?>(null) }
    var showEditor by remember { mutableStateOf(false) }
    var deleteTarget by remember { mutableStateOf<TaskEntity?>(null) }

    val visible = when (filter) {
        TaskFilter.OPEN -> tasks.filter { it.status != TaskStatus.DONE }
        TaskFilter.DONE -> tasks.filter { it.status == TaskStatus.DONE }.sortedByDescending { it.completedAt ?: 0L }
        TaskFilter.ALL -> tasks
    }
    val unscheduled = visible.filter { it.startAt == null }
    val scheduled = visible.filter { it.startAt != null }
    val seriesGroups: List<Pair<String, List<TaskEntity>>> = listOf(
        "مجدولة" to scheduled,
        "بلا وقت" to unscheduled,
    )

    Column(modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 16.dp)) {
        ScreenHeader("المهام", "${tasks.count { it.status != TaskStatus.DONE }} مهمة مفتوحة")
        Row(
            Modifier.fillMaxWidth().padding(vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                Modifier.weight(1f).horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                TaskFilter.entries.forEach { f ->
                    FilterChip(selected = filter == f, onClick = { filter = f }, label = { Text(f.label) })
                }
            }
            Button(onClick = { editorTask = null; showEditor = true }) { Text("+ مهمة") }
        }

        if (visible.isEmpty()) {
            EmptyText(
                when (filter) {
                    TaskFilter.OPEN -> "لا مهام مفتوحة. أضف مهمة جديدة أو حوّل فكرة من الصندوق."
                    TaskFilter.DONE -> "لا مهام مكتملة بعد."
                    TaskFilter.ALL -> "لا مهام بعد."
                }
            )
        }

        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            seriesGroups.forEach { (title, list) ->
                if (list.isNotEmpty()) {
                    item(key = "header_$title") {
                        SectionHeader(title, trailing = "${list.size}")
                    }
                    items(list, key = { it.id }) { task ->
                        Column {
                            TaskRow(
                                task = task,
                                categories = categories,
                                onToggle = {
                                    scope.launch { repo.setCompleted(task.id, task.status != TaskStatus.DONE) }
                                },
                                onClick = { editorTask = task; showEditor = true },
                            )
                            Row(
                                Modifier.fillMaxWidth().padding(start = 8.dp),
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                val rule = RecurrenceRule.parse(task.recurrenceRule)
                                if (rule != null) {
                                    StatusChip("🔁 ${rule.describe()}", MintGreen)
                                }
                                if (task.actualSeconds > 0) {
                                    StatusChip("فعلي: ${Formats.durationAr((task.actualSeconds / 60).toInt())}")
                                }
                                if (task.status == TaskStatus.DONE) {
                                    StatusChip("مكتملة")
                                }
                                TextButton(onClick = { editorTask = task; showEditor = true }) { Text("تعديل") }
                                TextButton(onClick = { deleteTarget = task }) { Text("حذف") }
                            }
                        }
                    }
                    item(key = "spacer_$title") { Text("", fontWeight = FontWeight.Normal) }
                }
            }
        }
    }

    if (showEditor) {
        TaskEditorDialog(
            task = editorTask,
            categories = categories,
            onDismiss = { showEditor = false; editorTask = null },
            onSaved = { showEditor = false; editorTask = null },
        )
    }

    deleteTarget?.let { target ->
        ConfirmDialog(
            title = "حذف المهمة",
            text = "هل تريد حذف «${target.title}»؟",
            onDismiss = { deleteTarget = null },
            onConfirm = {
                scope.launch { repo.deleteTask(target.id) }
                deleteTarget = null
            },
        )
    }
}
