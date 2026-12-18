package com.anterago.minttea.feature.blocking

import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.anterago.minttea.data.Prefs
import com.anterago.minttea.service.BlockingMonitorService
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

data class InstalledApp(val pkg: String, val label: String)

fun launchableApps(context: Context): List<InstalledApp> {
    val pm = context.packageManager
    val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
    return pm.queryIntentActivities(intent, 0)
        .map { InstalledApp(it.activityInfo.packageName, it.loadLabel(pm).toString()) }
        .distinctBy { it.pkg }
        .sortedBy { it.label }
}

@Composable
fun BlockingScreen(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val prefs = remember { Prefs(context) }
    val scope = rememberCoroutineScope()
    // الحالة المحلية هي مصدر التعديل؛ نقرأ المخزّن مرة واحدة عند الفتح.
    var blocked by remember { mutableStateOf<Set<String>>(emptySet()) }
    LaunchedEffect(Unit) { blocked = prefs.blocked.first() }
    val persistedEnabled by prefs.blockingEnabled.collectAsState(initial = false)
    var enabled by remember(persistedEnabled) { mutableStateOf(persistedEnabled) }
    val apps = remember { launchableApps(context) }
    var info by remember { mutableStateOf("") }

    // الحالة تُقرأ من الذاكرة كل ثانية، لا نعتمد على إعادة الرسم عند تغيير الحظر فقط.
    LaunchedEffect(Unit) {
        while (true) {
            val src = when (BlockingEngine.source) {
                BlockSource.ACCESSIBILITY -> "إمكانية الوصول"
                BlockSource.OVERLAY_POLLING -> "الـ Overlay (فحص UsageStats)"
            }
            val app = BlockingEngine.lastForeground.ifBlank { "لا شيء" }
            val ms = BlockingEngine.lastDetectionMs
            info = "مصدر الكشف: $src — آخر تطبيق: $app" +
                if (ms > 0) " — $ms مللي" else ""
            delay(1_000)
        }
    }

    Column(modifier.fillMaxSize().padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("الحظر", style = MaterialTheme.typography.titleLarge)

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("تفعيل الحظر")
            Switch(checked = enabled, onCheckedChange = { value ->
                enabled = value
                BlockingEngine.setEnabled(value)
                scope.launch {
                    prefs.setBlockingEnabled(value)
                    prefs.appendLog(if (value) "تفعيل الحظر" else "إيقاف الحظر")
                }
                val i = Intent(context, BlockingMonitorService::class.java)
                if (value) context.startForegroundService(i) else context.stopService(i)
            })
        }

        Text(info, style = MaterialTheme.typography.bodySmall)

        Button(onClick = {
            context.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION))
        }) { Text("صلاحية الـ Overlay") }

        Button(onClick = {
            BlockingEngine.setEnabled(true)
            BlockingEngine.onForeground(context, blocked.firstOrNull() ?: "com.android.settings")
            scope.launch { prefs.appendLog("إظهار تجريبي للـ Overlay") }
        }) { Text("إظهار تجريبي فوري") }

        Text("اختر ما يُحظر (${blocked.size})", style = MaterialTheme.typography.titleMedium)

        LazyColumn(Modifier.weight(1f)) {
            items(apps, key = { it.pkg }) { app ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(app.label, modifier = Modifier.weight(1f))
                    Checkbox(
                        checked = app.pkg in blocked,
                        onCheckedChange = { on ->
                            val next = if (on) blocked + app.pkg else blocked - app.pkg
                            blocked = next
                            BlockingEngine.updateBlocked(next)
                            scope.launch { prefs.setBlocked(next) }
                        },
                    )
                }
            }
        }
    }
}
