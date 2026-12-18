package com.anterago.minttea.service

import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.IBinder
import android.os.SystemClock
import androidx.core.app.ServiceCompat
import com.anterago.minttea.data.Prefs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class FocusTimerService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var ticker: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> {
                val duration = intent.getLongExtra(EXTRA_DURATION_MS, DEFAULT_DURATION_MS)
                // الإشعار الدائم أولًا: يمنع خطأ المهلة (5 ثوان) قبل كتابة DataStore.
                startForegroundCompat("${duration / 60_000} دقيقة")
                scope.launch {
                    Prefs(this@FocusTimerService)
                        .startTimer(duration, System.currentTimeMillis(), SystemClock.elapsedRealtime())
                    tick()
                }
            }
            ACTION_STOP -> scope.launch { finish("إيقاف الجلسة", notify = false) }
            ACTION_EXPIRE -> scope.launch { finish("انتهت الجلسة", notify = true) }
            // ACTION_RESUME أو إعادة تشغيل النظام (intent == null).
            else -> scope.launch { resumeOrStop() }
        }
        return START_STICKY
    }

    private suspend fun resumeOrStop() {
        val t = Prefs(this).currentTimer()
        val left = t.remainingMs(SystemClock.elapsedRealtime(), System.currentTimeMillis())
        // أولًا: الخدمة قد تُشغَّل بـstartForegroundService من BootReceiver.
        startForegroundCompat("جلسة مستعادة")
        if (!t.active) {
            stopSelf()
            return
        }
        if (left <= 0L) {
            finish("وُجدت جلسة منتهية عند الاستعادة", notify = true)
            return
        }
        // إعادة التشغيل تمحو المنبّه من نظام أندرويد: أعد جدولته للوقت المتبقي.
        AlarmScheduler.schedule(this, System.currentTimeMillis() + left)
        tick()
    }

    private fun startForegroundCompat(text: String) {
        ServiceCompat.startForeground(
            this, 41, Notify.build(this, "جلسة تركيز", text),
            if (android.os.Build.VERSION.SDK_INT >= 34) android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0,
        )
    }

    private fun tick() {
        ticker?.cancel()
        ticker = scope.launch {
            val prefs = Prefs(this@FocusTimerService)
            while (true) {
                val t = prefs.timer.first()
                if (!t.active) { stopSelf(); return@launch }
                val left = t.remainingMs(SystemClock.elapsedRealtime(), System.currentTimeMillis())
                if (left <= 0L) {
                    finish("انتهت الجلسة", notify = true)
                    return@launch
                }
                val m = left / 60_000
                val s = (left % 60_000) / 1000
                getSystemService(NotificationManager::class.java)
                    .notify(41, Notify.build(this@FocusTimerService, "جلسة تركيز", "%02d:%02d".format(m, s)))
                delay(1_000)
            }
        }
    }

    /** مسار واحد للانتهاء والإيقاف: يلغي المنبّه وعمل WorkManager ثم يغلق الخدمة. */
    private suspend fun finish(reason: String, notify: Boolean) {
        val prefs = Prefs(this)
        val wasActive = prefs.currentTimer().active
        prefs.stopTimer()
        AlarmScheduler.cancel(this)
        if (wasActive) {
            prefs.appendLog(reason)
            if (notify) Notify.showDone(this)
        }
        ticker?.cancel()
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        ticker?.cancel()
        super.onDestroy()
    }

    companion object {
        const val ACTION_START = "com.anterago.minttea.START"
        const val ACTION_STOP = "com.anterago.minttea.STOP"
        const val ACTION_EXPIRE = "com.anterago.minttea.EXPIRE"
        const val ACTION_RESUME = "com.anterago.minttea.RESUME"
        const val EXTRA_DURATION_MS = "duration_ms"
        const val DEFAULT_DURATION_MS = 25 * 60_000L

        fun start(context: Context, durationMs: Long) {
            context.startForegroundService(
                Intent(context, FocusTimerService::class.java)
                    .setAction(ACTION_START)
                    .putExtra(EXTRA_DURATION_MS, durationMs)
            )
        }

        fun stop(context: Context) {
            context.startService(Intent(context, FocusTimerService::class.java).setAction(ACTION_STOP))
        }
    }
}
