package com.anterago.minttea.service

import android.app.Service
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.ServiceCompat
import com.anterago.minttea.feature.blocking.BlockSource
import com.anterago.minttea.feature.blocking.BlockingEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class BlockingMonitorService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ServiceCompat.startForeground(
            this, 42, Notify.build(this, "الحظر مفعّل", "يراقب التطبيق الأمامي"),
            if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0,
        )
        // حالة الحظر تُحمَّل في MintApp عند إنشاء العملية.
        scope.launch {
            val usm = getSystemService(UsageStatsManager::class.java)
            while (true) {
                val fg = latestForeground(usm, System.currentTimeMillis())
                if (fg != null) {
                    BlockingEngine.onForeground(this@BlockingMonitorService, fg, BlockSource.OVERLAY_POLLING)
                }
                delay(1_000)
            }
        }
    }

    private fun latestForeground(usm: UsageStatsManager, now: Long): String? {
        return runCatching {
            val events = usm.queryEvents(now - 5_000, now)
            val e = UsageEvents.Event()
            var last: String? = null
            while (events.hasNextEvent()) {
                events.getNextEvent(e)
                @Suppress("DEPRECATION")
                if (e.eventType == UsageEvents.Event.MOVE_TO_FOREGROUND) last = e.packageName
            }
            last
        }.getOrNull()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_STICKY

    override fun onDestroy() {
        scope.coroutineContext.cancelChildren()
        super.onDestroy()
    }
}
