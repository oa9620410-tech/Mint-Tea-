package com.anterago.minttea.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.anterago.minttea.MainActivity

object Notify {
    const val CHANNEL = "minttea_ongoing"
    const val CHANNEL_TASKS = "minttea_tasks"
    const val CHANNEL_HABITS = "minttea_habits"

    fun ensureChannel(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(CHANNEL) == null) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL, "الجلسة والحظر", NotificationManager.IMPORTANCE_LOW)
            )
        }
        if (nm.getNotificationChannel(CHANNEL_TASKS) == null) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_TASKS, "تذكيرات المهام", NotificationManager.IMPORTANCE_HIGH)
            )
        }
        if (nm.getNotificationChannel(CHANNEL_HABITS) == null) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_HABITS, "تذكيرات العادات", NotificationManager.IMPORTANCE_DEFAULT)
            )
        }
    }

    private fun openApp(context: Context): PendingIntent = PendingIntent.getActivity(
        context, 0, Intent(context, MainActivity::class.java),
        PendingIntent.FLAG_IMMUTABLE,
    )

    fun build(context: Context, title: String, text: String): Notification {
        ensureChannel(context)
        return NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle(title)
            .setContentText(text)
            .setOngoing(true)
            .setContentIntent(openApp(context))
            .build()
    }

    private fun buildReminder(context: Context, channel: String, title: String, text: String): Notification {
        ensureChannel(context)
        return NotificationCompat.Builder(context, channel)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle(title)
            .setContentText(text)
            .setAutoCancel(true)
            .setContentIntent(openApp(context))
            .build()
    }

    /** إشعار انتهاء الجلسة؛ يستخدمه مسار الخدمة وعامل WorkManager. */
    fun showDone(context: Context) {
        ensureChannel(context)
        context.getSystemService(NotificationManager::class.java)
            .notify(43, buildReminder(context, CHANNEL, "انتهت الجلسة", "أحسنت — أنهيت جلسة التركيز"))
    }

    fun showTaskReminder(context: Context, id: Int, title: String, text: String) {
        context.getSystemService(NotificationManager::class.java)
            .notify(id, buildReminder(context, CHANNEL_TASKS, title, text))
    }

    fun showHabitReminder(context: Context, id: Int, title: String, text: String) {
        context.getSystemService(NotificationManager::class.java)
            .notify(id, buildReminder(context, CHANNEL_HABITS, title, text))
    }
}
