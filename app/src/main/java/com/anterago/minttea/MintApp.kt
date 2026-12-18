package com.anterago.minttea

import android.app.Application
import com.anterago.minttea.feature.blocking.BlockingEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class MintApp : Application() {
    override fun onCreate() {
        super.onCreate()
        AppGraph.init(this)
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            // الحالة في الذاكرة تُفقد مع قتل العملية: أعد تحميلها من DataStore.
            val prefs = AppGraph.prefs
            BlockingEngine.updateBlocked(prefs.blocked.first())
            BlockingEngine.setEnabled(prefs.blockingEnabled.first())

            runCatching {
                AppGraph.repository.ensureSeedCategories()
                AppGraph.repository.resyncReminders()
            }
        }
    }
}
