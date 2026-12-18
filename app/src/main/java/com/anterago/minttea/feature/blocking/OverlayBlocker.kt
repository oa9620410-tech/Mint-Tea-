package com.anterago.minttea.feature.blocking

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

class OverlayBlocker(private val context: Context) : Blocker {
    private val main = Handler(Looper.getMainLooper())
    private val wm = context.getSystemService(WindowManager::class.java)
    private var view: View? = null

    // النافذة تُضاف وتُزال على الخيط الرئيسي فقط؛ هذه العلامة تمنع الإضافة المكررة.
    @Volatile
    override var isShowing: Boolean = false
        private set

    override fun show(packageName: String) {
        if (isShowing || !Settings.canDrawOverlays(context)) return
        isShowing = true
        main.post { addView(packageName) }
    }

    private fun addView(packageName: String) {
        if (view != null) return
        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(Color.parseColor("#F21B1B1B"))
            setPadding(48, 48, 48, 48)
        }
        root.addView(TextView(context).apply {
            text = "أوقفك Mint Tea"
            textSize = 28f
            setTextColor(Color.WHITE)
        })
        root.addView(TextView(context).apply {
            text = packageName
            textSize = 14f
            setTextColor(Color.LTGRAY)
        })
        root.addView(Button(context).apply {
            text = "اخرج"
            setOnClickListener {
                hide()
                val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                runCatching { context.startActivity(home) }
            }
        })

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply { gravity = Gravity.CENTER }

        runCatching { wm.addView(root, params) }
            .onSuccess { view = root }
            .onFailure { isShowing = false }
    }

    override fun hide() {
        if (!isShowing && view == null) return
        isShowing = false
        main.post {
            view?.let { runCatching { wm.removeView(it) } }
            view = null
        }
    }
}
