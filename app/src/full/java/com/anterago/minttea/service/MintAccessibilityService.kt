package com.anterago.minttea.service

import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityEvent
import com.anterago.minttea.feature.blocking.BlockSource
import com.anterago.minttea.feature.blocking.BlockingEngine

class MintAccessibilityService : AccessibilityService() {
    override fun onServiceConnected() {
        super.onServiceConnected()
        BlockingEngine.onForeground(this, packageName, BlockSource.ACCESSIBILITY)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null || event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = event.packageName?.toString() ?: return
        BlockingEngine.onForeground(this, pkg, BlockSource.ACCESSIBILITY)
    }

    override fun onInterrupt() = Unit
}
