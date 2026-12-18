package com.anterago.minttea.service

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.anterago.minttea.data.Prefs
import java.util.concurrent.TimeUnit

object AlarmScheduler {
    fun exactAllowed(context: Context): Boolean {
        val am = context.getSystemService(AlarmManager::class.java)
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.S || am.canScheduleExactAlarms()
    }

    /** يعيد true إن جُدول منبّه دقيق، وfalse إن استُخدم WorkManager غير الدقيق. */
    fun schedule(context: Context, triggerAtMillis: Long): Boolean {
        cancel(context)
        if (exactAllowed(context)) {
            context.getSystemService(AlarmManager::class.java)
                .setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, expireIntent(context))
            return true
        }
        val delay = (triggerAtMillis - System.currentTimeMillis()).coerceAtLeast(0L)
        WorkManager.getInstance(context).enqueueUniqueWork(
            WORK,
            ExistingWorkPolicy.REPLACE,
            OneTimeWorkRequestBuilder<TimerExpiryWorker>()
                .setInitialDelay(delay, TimeUnit.MILLISECONDS)
                .build(),
        )
        return false
    }

    /** يلغي أي انتهاء مجدول: منبّه دقيق أو عمل WorkManager. */
    fun cancel(context: Context) {
        context.getSystemService(AlarmManager::class.java).cancel(expireIntent(context))
        WorkManager.getInstance(context).cancelUniqueWork(WORK)
    }

    // يجب أن يطابق الـIntent المستخدم في cancel، لذا الإجراء واحد للجدولة والإلغاء.
    private fun expireIntent(context: Context): PendingIntent = PendingIntent.getService(
        context, 7,
        Intent(context, FocusTimerService::class.java).setAction(FocusTimerService.ACTION_EXPIRE),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private const val WORK = "timer_expiry"
}

// CoroutineWorker لأننا نكتب في DataStore. لا نستدعي FocusTimerService.stop من
// العامل: تشغيل خدمة من الخلفية ممنوع منذ أندرويد 8.
class TimerExpiryWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val prefs = Prefs(applicationContext)
        // إن انتهى المؤقت من الخدمة أولًا فالعمل أُلغي؛ لا تسجّل سطرًا مكررًا.
        if (prefs.currentTimer().active) {
            prefs.stopTimer()
            prefs.appendLog("انتهت الجلسة (بديل WorkManager)")
            Notify.showDone(applicationContext)
        }
        applicationContext.stopService(Intent(applicationContext, FocusTimerService::class.java))
        return Result.success()
    }
}
