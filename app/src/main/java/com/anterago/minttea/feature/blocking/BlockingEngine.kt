package com.anterago.minttea.feature.blocking

import android.content.Context
import android.os.SystemClock
import android.util.Log

/** من أين جاء الكشف الحالي. يُعرض في شاشة الحظر. */
enum class BlockSource { ACCESSIBILITY, OVERLAY_POLLING }

object BlockingEngine {
    private const val TAG = "BlockingEngine"

    @Volatile private var blocked: Set<String> = emptySet()
    @Volatile private var enabled = false
    @Volatile var source: BlockSource = BlockSource.OVERLAY_POLLING
        private set
    @Volatile var lastForeground: String = ""
        private set
    @Volatile var lastDetectionMs: Long = 0L
        private set

    private var blocker: Blocker? = null

    val isShowing: Boolean get() = blocker?.isShowing == true

    fun setEnabled(value: Boolean) { enabled = value }

    fun updateBlocked(packages: Set<String>) { blocked = packages }

    fun onForeground(context: Context, packageName: String, from: BlockSource = BlockSource.OVERLAY_POLLING) {
        val t0 = SystemClock.elapsedRealtime()
        if (!enabled) return
        lastForeground = packageName
        source = from
        if (packageName == context.packageName) { blocker?.hide(); return }
        if (packageName !in blocked) {
            if (blocker?.isShowing == true) blocker?.hide()
            return
        }
        val b = blocker ?: OverlayBlocker(context.applicationContext).also { blocker = it }
        if (!b.isShowing) b.show(packageName)
        lastDetectionMs = SystemClock.elapsedRealtime() - t0
        Log.d(TAG, "block $packageName via $from, overlay=${b.isShowing}, took=${lastDetectionMs}ms")
    }
}
