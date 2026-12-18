package com.anterago.minttea.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.anterago.minttea.AppGraph
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** يستقبل تذكيرات المهام والعادات من AlarmManager ويعرض الإشعار. */
class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        val requestCode = intent.getIntExtra(EXTRA_REQUEST_CODE, 0)
        when (action) {
            ACTION_TASK_BEFORE, ACTION_TASK_START, ACTION_TASK_DUE -> {
                val title = intent.getStringExtra(EXTRA_TITLE) ?: "تذكير مهمة"
                val text = intent.getStringExtra(EXTRA_TEXT) ?: return
                Notify.showTaskReminder(context, requestCode, title, text)
            }
            ACTION_HABIT -> {
                val habitId = intent.getStringExtra(EXTRA_ENTITY_ID) ?: return
                val pending = goAsync()
                CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
                    try {
                        val habit = AppGraph.repository.getHabit(habitId)
                        if (habit != null) {
                            Notify.showHabitReminder(context, requestCode, "تذكير عادة", habit.name)
                            // التذكير التالي: الغد أو اليوم المجدول التالي.
                            AppGraph.reminders.rescheduleHabit(habit)
                        }
                    } finally {
                        pending.finish()
                    }
                }
            }
        }
    }

    companion object {
        const val ACTION_TASK_BEFORE = "com.anterago.minttea.reminder.TASK_BEFORE"
        const val ACTION_TASK_START = "com.anterago.minttea.reminder.TASK_START"
        const val ACTION_TASK_DUE = "com.anterago.minttea.reminder.TASK_DUE"
        const val ACTION_HABIT = "com.anterago.minttea.reminder.HABIT"

        const val EXTRA_REQUEST_CODE = "request_code"
        const val EXTRA_TITLE = "title"
        const val EXTRA_TEXT = "text"
        const val EXTRA_ENTITY_ID = "entity_id"

        fun intentFor(context: Context, action: String, requestCode: Int, entityId: String): Intent =
            Intent(context, ReminderReceiver::class.java)
                .setAction(action)
                .putExtra(EXTRA_REQUEST_CODE, requestCode)
                .putExtra(EXTRA_ENTITY_ID, entityId)
    }
}
