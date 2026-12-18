package com.anterago.minttea.feature.more

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.anterago.minttea.AppGraph
import com.anterago.minttea.data.Prefs
import com.anterago.minttea.domain.Formats
import com.anterago.minttea.service.ReminderScheduler
import com.anterago.minttea.ui.CategoryDot
import com.anterago.minttea.ui.MintAmber
import com.anterago.minttea.ui.MintGreen
import com.anterago.minttea.ui.ScreenHeader
import com.anterago.minttea.ui.SectionHeader
import com.anterago.minttea.ui.StatusChip
import com.anterago.minttea.ui.categoryColor
import kotlinx.coroutines.launch

enum class Overlay(val title: String) {
    INBOX("صندوق الأفكار"),
    FOCUS("التركيز والمؤقت"),
    BLOCKING("الحظر"),
    USAGE("متابعة الاستخدام"),
    STATUS("الحالة والفحوصات"),
    SETTINGS("الإعدادات والمزامنة"),
}

@Composable
fun MoreScreen(modifier: Modifier = Modifier, onOpen: (Overlay) -> Unit) {
    val repo = AppGraph.repository
    val ideas by repo.observeIdeas().collectAsState(initial = emptyList())
    val pendingTasks by repo.observeTasks().collectAsState(initial = emptyList())
    val openIdeas = ideas.count { it.convertedTaskId == null }

    Column(
        modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        ScreenHeader("المزيد", "أدوات التركيز والحظر والمتابعة والإعدادات")
        MoreCard("صندوق الأفكار", if (openIdeas > 0) "$openIdeas فكرة غير محوّلة" else "أفكار ومهام غير مجدولة") { onOpen(Overlay.INBOX) }
        MoreCard("التركيز والمؤقت", "جلسات تركيز 1/5/25 دقيقة") { onOpen(Overlay.FOCUS) }
        MoreCard("الحظر", "حظر التطبيقات المختارة أثناء التركيز") { onOpen(Overlay.BLOCKING) }
        MoreCard("متابعة الاستخدام", "أعلى التطبيقات استخدامًا آخر 24 ساعة") { onOpen(Overlay.USAGE) }
        MoreCard("الحالة والفحوصات", "الصلاحيات، المنبّه الدقيق، وتقرير التشخيص") { onOpen(Overlay.STATUS) }
        MoreCard("الإعدادات والمزامنة", "التذكيرات، التصنيفات، وحالة التغييرات المحلية") { onOpen(Overlay.SETTINGS) }
        if (pendingTasks.isNotEmpty()) {
            Text(
                "إجمالي المهام المخزّنة محليًا: ${pendingTasks.size}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun MoreCard(title: String, subtitle: String, onClick: () -> Unit) {
    Card(Modifier.fillMaxWidth().clickable { onClick() }) {
        Row(
            Modifier.fillMaxWidth().padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text("‹", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
fun SettingsScreen(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val repo = AppGraph.repository
    val scope = rememberCoroutineScope()
    val prefs = remember { Prefs(context) }
    val lead by prefs.reminderLeadMinutes.collectAsState(initial = ReminderScheduler.DEFAULT_LEAD_MINUTES)
    val pendingSync by repo.observePendingSyncCount().collectAsState(initial = 0)
    val categories by repo.observeCategories().collectAsState(initial = emptyList())
    val tasks by repo.observeAllTasksFlat().collectAsState(initial = emptyList())

    var notificationsGranted by remember {
        mutableStateOf(
            Build.VERSION.SDK_INT < 33 ||
                context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        )
    }
    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        notificationsGranted = granted
    }
    var exactAllowed by remember {
        mutableStateOf(
            Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
                context.getSystemService(android.app.AlarmManager::class.java).canScheduleExactAlarms()
        )
    }
    var showCategoryDialog by remember { mutableStateOf(false) }
    var newCategoryName by remember { mutableStateOf("") }

    Column(
        modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        ScreenHeader("الإعدادات والمزامنة")

        SectionHeader("الإشعارات والصلاحيات")
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            Text("إشعارات التذكيرات", modifier = Modifier.weight(1f))
            StatusChip(if (notificationsGranted) "مفعّلة" else "متوقفة", if (notificationsGranted) MintGreen else MintAmber)
        }
        if (!notificationsGranted) {
            OutlinedButton(onClick = {
                if (Build.VERSION.SDK_INT >= 33) notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }) { Text("السماح بالإشعارات") }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            Text("المنبّه الدقيق (للتذكيرات في وقتها)", modifier = Modifier.weight(1f))
            StatusChip(if (exactAllowed) "متاح" else "غير متاح", if (exactAllowed) MintGreen else MintAmber)
        }
        if (!exactAllowed) {
            OutlinedButton(onClick = {
                runCatching { context.startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM)) }
                exactAllowed = AlarmExactCheck(context)
            }) { Text("السماح بالمنبّه الدقيق") }
            Text(
                "بدون هذا الإذن تعمل التذكيرات بمنبّه غير دقيق وقد تتأخر قليلًا.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        OutlinedButton(onClick = {
            runCatching {
                val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                context.startActivity(intent)
            }
        }) { Text("إعدادات إشعارات التطبيق") }

        SectionHeader("التذكير قبل بدء المهمة")
        Row(
            Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            listOf(0, 5, 10, 15, 30, 60).forEach { minutes ->
                FilterChip(
                    selected = lead == minutes,
                    onClick = {
                        scope.launch {
                            prefs.setReminderLeadMinutes(minutes)
                            repo.resyncReminders()
                        }
                    },
                    label = { Text(if (minutes == 0) "بلا" else "$minutes د") },
                )
            }
        }
        Text(
            "يُطبَّق على كل المهام المجدولة. تذكيرات البدء والموعد النهائي تبقى دائمًا.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        SectionHeader("التصنيفات")
        categories.forEach { cat ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CategoryDot(categoryColor(cat.colorArgb))
                Text(cat.name, style = MaterialTheme.typography.bodyMedium)
            }
        }
        OutlinedButton(onClick = { showCategoryDialog = true }) { Text("+ تصنيف جديد") }

        SectionHeader("المزامنة والبيانات")
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("التخزين المحلي أولًا", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Text(
                    "المهام والعادات والأفكار محفوظة في قاعدة بيانات محلية وتعمل دون إنترنت. " +
                        "المزامنة السحابية تحتاج حسابًا وتُضاف في مرحلة لاحقة.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text("تغييرات محلية بانتظار المزامنة: $pendingSync", style = MaterialTheme.typography.bodySmall, color = MintGreen)
                Text("إجمالي المهام المحفوظة: ${tasks.size}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Text(
            "لا يحتاج التطبيق إلى أي صلاحية إنترنت في هذه المرحلة، ولا توجد مفاتيح API في الكود.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }

    if (showCategoryDialog) {
        AlertDialog(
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
                            repo.createCategory(name, palette[categories.size % palette.size].toLong())
                            newCategoryName = ""
                            showCategoryDialog = false
                        }
                    }
                }) { Text("إضافة") }
            },
            dismissButton = { TextButton(onClick = { showCategoryDialog = false }) { Text("إلغاء") } },
        )
    }
}

private fun AlarmExactCheck(context: android.content.Context): Boolean =
    Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
        context.getSystemService(android.app.AlarmManager::class.java).canScheduleExactAlarms()
