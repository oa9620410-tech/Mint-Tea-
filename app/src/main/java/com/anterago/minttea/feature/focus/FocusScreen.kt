package com.anterago.minttea.feature.focus

import android.Manifest
import android.os.Build
import android.os.SystemClock
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.anterago.minttea.data.Prefs
import com.anterago.minttea.domain.TimerState
import com.anterago.minttea.service.AlarmScheduler
import com.anterago.minttea.service.FocusTimerService
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun FocusScreen(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val prefs = remember { Prefs(context) }
    val scope = rememberCoroutineScope()
    val state by prefs.timer.collectAsState(initial = TimerState())
    var minutes by remember { mutableLongStateOf(25L) }
    var nowElapsed by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    var note by remember { mutableStateOf("") }

    val notifPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }

    LaunchedEffect(state.active) {
        while (state.active) {
            nowElapsed = SystemClock.elapsedRealtime()
            delay(500)
        }
    }
    val remaining = state.remainingMs(nowElapsed, System.currentTimeMillis())

    Column(modifier.fillMaxSize().padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("المؤقت", style = MaterialTheme.typography.titleLarge)
        Text(
            "%02d:%02d".format(remaining / 60_000, (remaining % 60_000) / 1000),
            style = MaterialTheme.typography.displayMedium,
        )

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(1L, 5L, 25L).forEach { m ->
                FilterChip(selected = minutes == m, onClick = { minutes = m }, label = { Text("$m د") })
            }
        }

        Button(onClick = {
            if (Build.VERSION.SDK_INT >= 33) notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
            FocusTimerService.start(context, minutes * 60_000L)
            val exact = AlarmScheduler.schedule(context, System.currentTimeMillis() + minutes * 60_000L)
            note = if (exact) "منبّه دقيق" else "منبّه غير دقيق (WorkManager)"
            scope.launch { prefs.appendLog("بدء جلسة $minutes دقيقة") }
        }) { Text("ابدأ") }

        // الخدمة تكتب سطر السجل عند الإيقاف.
        Button(onClick = { FocusTimerService.stop(context) }) { Text("أوقف") }

        Text(note, style = MaterialTheme.typography.bodySmall)
        if (state.active) {
            Text("الجلسة محسوبة من وقت البدء، لا من عداد في الذاكرة.", style = MaterialTheme.typography.bodySmall)
        }
    }
}
