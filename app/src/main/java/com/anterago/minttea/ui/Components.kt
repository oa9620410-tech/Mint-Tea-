package com.anterago.minttea.ui

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.anterago.minttea.data.local.TaskEntity
import com.anterago.minttea.data.local.TaskPriority
import com.anterago.minttea.data.local.TaskStatus
import com.anterago.minttea.domain.Formats
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

val MintGreen = Color(0xFF2E6B4F)
val MintGreenSoft = Color(0xFFE3F0E8)
val MintAmber = Color(0xFFB26A00)
val MintAmberSoft = Color(0xFFFFF0D6)
val MintRed = Color(0xFFB3261E)
val MintRedSoft = Color(0xFFFBE4E2)

fun pickDate(context: Context, initial: LocalDate, onPick: (LocalDate) -> Unit) {
    DatePickerDialog(
        context,
        { _, year, month, day -> onPick(LocalDate.of(year, month + 1, day)) },
        initial.year,
        initial.monthValue - 1,
        initial.dayOfMonth,
    ).show()
}

fun pickTime(context: Context, initial: LocalTime, onPick: (LocalTime) -> Unit) {
    TimePickerDialog(
        context,
        { _, hour, minute -> onPick(LocalTime.of(hour, minute)) },
        initial.hour,
        initial.minute,
        true,
    ).show()
}

fun categoryColor(argb: Long): Color = Color(argb.toInt())

fun priorityLabel(priority: TaskPriority): String = when (priority) {
    TaskPriority.NONE -> "بلا أولوية"
    TaskPriority.LOW -> "منخفضة"
    TaskPriority.MEDIUM -> "متوسطة"
    TaskPriority.HIGH -> "عالية"
}

fun priorityColor(priority: TaskPriority): Color = when (priority) {
    TaskPriority.NONE -> Color(0xFF7A8580)
    TaskPriority.LOW -> Color(0xFF3B6EA5)
    TaskPriority.MEDIUM -> MintAmber
    TaskPriority.HIGH -> MintRed
}

/** "14:30 – 15:30" أو "14:30" أو "بلا وقت". */
fun taskTimeRange(task: TaskEntity, zone: ZoneId = ZoneId.systemDefault()): String {
    val start = task.startAt ?: return "بلا وقت"
    val startTime = Formats.toLocalDateTime(start, zone)
    val end = com.anterago.minttea.domain.Schedule.endAt(start, task.plannedMinutes)
    return if (end != null) {
        "${Formats.timeAr(startTime.toLocalTime())} – ${Formats.timeAr(Formats.toLocalDateTime(end, zone).toLocalTime())}"
    } else {
        Formats.timeAr(startTime.toLocalTime())
    }
}

fun taskStatusLabel(task: TaskEntity): String = when (task.status) {
    TaskStatus.OPEN -> "مفتوحة"
    TaskStatus.IN_PROGRESS -> "قيد التنفيذ"
    TaskStatus.DONE -> "مكتملة"
}

@Composable
fun StatusChip(text: String, color: Color = MintGreen, bg: Color = MintGreenSoft) {
    Surface(color = bg, shape = RoundedCornerShape(50)) {
        Text(
            text,
            color = color,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Medium,
        )
    }
}

@Composable
fun CategoryDot(color: Color, modifier: Modifier = Modifier) {
    Box(modifier.size(10.dp).background(color, CircleShape))
}

@Composable
fun SectionHeader(title: String, modifier: Modifier = Modifier, trailing: String? = null) {
    Row(
        modifier.fillMaxWidth().padding(top = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        if (trailing != null) {
            Text(trailing, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
fun ScreenHeader(title: String, subtitle: String? = null) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, color = MintGreen)
        if (subtitle != null) {
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
fun EmptyText(text: String) {
    Box(
        Modifier.fillMaxWidth().padding(vertical = 24.dp, horizontal = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
fun ErrorText(text: String?) {
    if (!text.isNullOrBlank()) {
        Text(text, color = MintRed, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
fun ConfirmDialog(
    title: String,
    text: String,
    confirmLabel: String = "حذف",
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = {
            TextButton(onClick = {
                onConfirm()
                onDismiss()
            }) { Text(confirmLabel, color = MintRed) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("إلغاء") }
        },
    )
}
