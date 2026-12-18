package com.anterago.minttea.feature.status

import android.accessibilityservice.AccessibilityServiceInfo
import android.app.AlarmManager
import android.app.AppOpsManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.os.Process
import android.provider.Settings
import android.view.accessibility.AccessibilityManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.anterago.minttea.BuildConfig
import com.anterago.minttea.data.Prefs
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first

data class Checks(
    val usage: Boolean,
    val overlay: Boolean,
    val accessibility: Boolean,
    val exactAlarm: Boolean,
    val batteryExempt: Boolean,
)

fun readChecks(context: Context): Checks {
    val appOps = context.getSystemService(AppOpsManager::class.java)
    // unsafeCheckOpNoThrow أُضيف في API 29؛ على 26–28 نستخدم الدالة القديمة (تُعطي تحذير إهمال فقط).
    @Suppress("DEPRECATION")
    val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        appOps.unsafeCheckOpNoThrow(
            AppOpsManager.OPSTR_GET_USAGE_STATS,
            Process.myUid(),
            context.packageName,
        )
    } else {
        appOps.checkOpNoThrow(
            AppOpsManager.OPSTR_GET_USAGE_STATS,
            Process.myUid(),
            context.packageName,
        )
    }
    val usage = mode == AppOpsManager.MODE_ALLOWED

    val accessibility = BuildConfig.FLAVOR == "full" && context
        .getSystemService(AccessibilityManager::class.java)
        .getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
        .any { it.resolveInfo.serviceInfo.name == "com.anterago.minttea.service.MintAccessibilityService" }

    val alarm = context.getSystemService(AlarmManager::class.java)
    val exact = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarm.canScheduleExactAlarms()

    return Checks(
        usage = usage,
        overlay = Settings.canDrawOverlays(context),
        accessibility = accessibility,
        exactAlarm = exact,
        batteryExempt = context.getSystemService(PowerManager::class.java)
            .isIgnoringBatteryOptimizations(context.packageName),
    )
}

@Composable
fun StatusScreen(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val full = BuildConfig.FLAVOR == "full"
    val prefs = remember { Prefs(context) }
    var checks by remember { mutableStateOf(readChecks(context)) }
    var log by remember { mutableStateOf("") }

    LaunchedEffect(Unit) {
        while (true) {
            checks = readChecks(context)
            log = prefs.log.first()
            delay(2000)
        }
    }

    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text("فحوصات المرحلة صفر", style = MaterialTheme.typography.titleLarge)
        CheckRow("صلاحية الاستخدام", checks.usage)
        CheckRow("الـ Overlay", checks.overlay)
        if (full) CheckRow("خدمة إمكانية الوصول", checks.accessibility)
        CheckRow("المنبّه الدقيق", checks.exactAlarm)
        CheckRow("استثناء البطارية", checks.batteryExempt)

        if (!checks.exactAlarm) {
            Text(
                "المنبّه الدقيق غير متاح — التأخير ممكن",
                style = MaterialTheme.typography.bodySmall,
            )
        }

        Spacer(Modifier.height(8.dp))
        Button(onClick = { context.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)) }) {
            Text("إعدادات الاستخدام")
        }
        OutlinedButton(onClick = {
            context.startActivity(
                Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}"))
            )
        }) { Text("إعدادات الـ Overlay") }

        if (full && !checks.accessibility) {
            OutlinedButton(onClick = {
                context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            }) { Text("إعدادات إمكانية الوصول") }
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !checks.exactAlarm) {
            OutlinedButton(onClick = {
                context.startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM))
            }) { Text("السماح بالمنبّه الدقيق") }
        }

        Spacer(Modifier.height(8.dp))
        Button(onClick = {
            val text = buildString {
                appendLine("Mint Tea — تقرير المرحلة صفر")
                appendLine("الجهاز: ${Build.MANUFACTURER} ${Build.MODEL} (API ${Build.VERSION.SDK_INT})")
                appendLine("Flavor: ${BuildConfig.FLAVOR}")
                appendLine("الاستخدام: ${checks.usage}")
                appendLine("Overlay: ${checks.overlay}")
                if (full) appendLine("إمكانية الوصول: ${checks.accessibility}")
                appendLine("منبّه دقيق: ${checks.exactAlarm}")
                appendLine("بطارية: ${checks.batteryExempt}")
                appendLine("الوقت: ${System.currentTimeMillis()}")
                appendLine("— السجل —")
                appendLine(log)
            }
            val send = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, text)
            }
            context.startActivity(Intent.createChooser(send, "تصدير التقرير"))
        }) { Text("تصدير التقرير") }

        HorizontalDivider()
        Text("السجل", style = MaterialTheme.typography.titleMedium)
        Text(log.ifBlank { "لا أحداث بعد" }, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun CheckRow(label: String, ok: Boolean) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label)
        Text(if (ok) "✔ نعم" else "✘ لا")
    }
}
