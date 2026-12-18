package com.anterago.minttea.feature.inbox

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import com.anterago.minttea.data.local.InboxIdeaEntity
import com.anterago.minttea.domain.Formats
import com.anterago.minttea.feature.tasks.TaskEditorDialog
import com.anterago.minttea.ui.ConfirmDialog
import com.anterago.minttea.ui.EmptyText
import com.anterago.minttea.ui.ErrorText
import com.anterago.minttea.ui.MintGreen
import com.anterago.minttea.ui.ScreenHeader
import com.anterago.minttea.ui.StatusChip
import kotlinx.coroutines.launch
import java.time.ZoneId

@Composable
fun InboxScreen(modifier: Modifier = Modifier) {
    val repo = AppGraph.repository
    val scope = rememberCoroutineScope()
    val zone = remember { ZoneId.systemDefault() }
    val ideas by repo.observeIdeas().collectAsState(initial = emptyList())
    val categories by repo.observeCategories().collectAsState(initial = emptyList())

    var quickText by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var editingIdea by remember { mutableStateOf<InboxIdeaEntity?>(null) }
    var deleteTarget by remember { mutableStateOf<InboxIdeaEntity?>(null) }
    var convertIdea by remember { mutableStateOf<InboxIdeaEntity?>(null) }

    Column(
        modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        ScreenHeader("صندوق الأفكار", "أفكار ومهام غير مجدولة — حوّلها إلى مهام عندما تجهز")

        Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = quickText,
                onValueChange = { quickText = it },
                label = { Text("فكرة جديدة…") },
                modifier = Modifier.weight(1f),
            )
            Button(onClick = {
                if (quickText.isBlank()) {
                    error = "اكتب نص الفكرة أولًا"
                } else {
                    scope.launch {
                        runCatching { repo.createIdea(quickText) }
                            .onSuccess { quickText = ""; error = null }
                            .onFailure { error = it.message }
                    }
                }
            }, modifier = Modifier.padding(top = 8.dp)) { Text("أضف") }
        }
        ErrorText(error)

        if (ideas.isEmpty()) {
            EmptyText("الصندوق فارغ. اكتب أي فكرة أو مهمة مؤجلة واحفظها هنا.")
        }

        ideas.forEach { idea ->
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(
                            idea.text,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.weight(1f),
                        )
                        if (idea.convertedTaskId != null) {
                            StatusChip("تحوّلت إلى مهمة")
                        }
                    }
                    if (!idea.notes.isNullOrBlank()) {
                        Text(idea.notes!!, style = MaterialTheme.typography.bodySmall)
                    }
                    Text(
                        "أُضيفت: ${Formats.shortDateAr(Formats.toLocalDate(idea.createdAt, zone))}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        TextButton(onClick = { editingIdea = idea }) { Text("تعديل") }
                        TextButton(onClick = { deleteTarget = idea }) { Text("حذف") }
                        if (idea.convertedTaskId == null) {
                            OutlinedButton(onClick = { convertIdea = idea }) { Text("تحويل إلى مهمة") }
                        }
                    }
                }
            }
        }
    }

    editingIdea?.let { idea ->
        var text by remember(idea.id) { mutableStateOf(idea.text) }
        var notes by remember(idea.id) { mutableStateOf(idea.notes ?: "") }
        AlertDialog(
            onDismissRequest = { editingIdea = null },
            title = { Text("تعديل الفكرة") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = text, onValueChange = { text = it }, label = { Text("النص") })
                    OutlinedTextField(value = notes, onValueChange = { notes = it }, label = { Text("ملاحظات (اختياري)") })
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    if (text.isNotBlank()) {
                        scope.launch {
                            repo.updateIdea(idea.id, text, notes)
                            editingIdea = null
                        }
                    }
                }) { Text("حفظ") }
            },
            dismissButton = { TextButton(onClick = { editingIdea = null }) { Text("إلغاء") } },
        )
    }

    deleteTarget?.let { target ->
        ConfirmDialog(
            title = "حذف الفكرة",
            text = "هل تريد حذف «${target.text}»؟",
            onDismiss = { deleteTarget = null },
            onConfirm = {
                scope.launch { repo.deleteIdea(target.id) }
                deleteTarget = null
            },
        )
    }

    convertIdea?.let { idea ->
        TaskEditorDialog(
            task = null,
            categories = categories,
            ideaId = idea.id,
            initialTitle = idea.text,
            initialNotes = idea.notes ?: "",
            onDismiss = { convertIdea = null },
            onSaved = { convertIdea = null },
        )
    }
}
