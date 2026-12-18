package com.anterago.minttea.feature.usage

import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class UsageRow(val label: String, val pkg: String, val minutes: Long, val lastUsed: Long)

fun queryTop(context: Context, limit: Int = 5): List<UsageRow> {
    val end = System.currentTimeMillis()
    val start = end - 24 * 60 * 60 * 1000L
    val stats = context.getSystemService(UsageStatsManager::class.java)
        .queryUsageStats(UsageStatsManager.INTERVAL_DAILY, start, end)
    val pm = context.packageManager
    return stats.asSequence()
        .filter { it.totalTimeInForeground > 0 }
        .sortedByDescending { it.totalTimeInForeground }
        .take(limit)
        .map { s ->
            val label = runCatching {
                pm.getApplicationLabel(pm.getApplicationInfo(s.packageName, 0)).toString()
            }.getOrDefault(s.packageName)
            UsageRow(label, s.packageName, s.totalTimeInForeground / 60_000, s.lastTimeUsed)
        }
        .toList()
}

@Composable
fun UsageScreen(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var rows by remember { mutableStateOf<List<UsageRow>>(emptyList()) }
    var status by remember { mutableStateOf("لم تُقرأ بعد") }

    fun refresh() {
        scope.launch {
            val t0 = System.currentTimeMillis()
            rows = withContext(Dispatchers.IO) { queryTop(context) }
            status = "${rows.size} تطبيقات — القراءة استغرقت ${System.currentTimeMillis() - t0} مللي"
        }
    }

    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text("أعلى 5 تطبيقات — آخر 24 ساعة", style = MaterialTheme.typography.titleLarge)
        Button(onClick = { context.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)) }) {
            Text("منح صلاحية الاستخدام")
        }
        Button(onClick = { refresh() }) { Text("اقرأ الآن") }
        Text(status, style = MaterialTheme.typography.bodySmall)
        rows.forEach { r ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(r.label, modifier = Modifier.weight(1f))
                Text("${r.minutes} د")
            }
            Text(r.pkg, style = MaterialTheme.typography.bodySmall)
        }
    }
}
