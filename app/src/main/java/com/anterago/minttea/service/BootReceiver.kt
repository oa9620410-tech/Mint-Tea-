package com.anterago.minttea.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.anterago.minttea.AppGraph
import com.anterago.minttea.data.Prefs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.Default).launch {
            try {
                val t = Prefs(context).timer.first()
                if (t.active) {
                    context.startForegroundService(
                        Intent(context, FocusTimerService::class.java)
                            .setAction(FocusTimerService.ACTION_RESUME)
                    )
                }
                // إعادة جدولة تذكيرات المهام والعادات بعد إعادة التشغيل.
                runCatching { AppGraph.repository.resyncReminders() }
            } finally {
                pending.finish()
            }
        }
    }
}
