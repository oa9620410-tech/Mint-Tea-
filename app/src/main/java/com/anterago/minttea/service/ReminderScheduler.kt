package com.anterago.minttea.service

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.anterago.minttea.data.Prefs
import com.anterago.minttea.data.local.HabitEntity
import com.anterago.minttea.data.local.HabitFrequency
import com.anterago.minttea.data.local.TaskEntity
import com.anterago.minttea.data.local.TaskStatus
import com.anterago.minttea.domain.Formats
import com.anterago.minttea.domain.HabitLogic
import kotlinx.coroutines.flow.first
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

/**
 * تذكيرات المهام والعادات عبر AlarmManager. يستخدم المنبّه الدقيق إن سُمح به،
 * وإلا يعود إلى منبّه غير دقيق (setAndAllowWhileIdle) دون طلب استثناءات إضافية.
 */
class ReminderScheduler(
    private val context: Context,
    private val prefs: Prefs? = null,
    private val zone: ZoneId = ZoneId.systemDefault(),
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val alarmManager: AlarmManager? = context.getSystemService(AlarmManager::class.java)

    private fun exactAllowed(): Boolean {
        val am = alarmManager ?: return false
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.S || am.canScheduleExactAlarms()
    }

    private fun setAlarm(triggerAt: Long, requestCode: Int, intent: Intent): Boolean {
        val am = alarmManager ?: return false
        if (triggerAt <= clock()) return false
        val pi = PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return runCatching {
            if (exactAllowed()) {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pi)
            } else {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pi)
            }
        }.isSuccess
    }

    private fun cancelAlarm(requestCode: Int, intent: Intent) {
        val am = alarmManager ?: return
        val pi = PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_NO_CREATE,
        ) ?: return
        am.cancel(pi)
        pi.cancel()
    }

    private fun taskIntent(action: String, requestCode: Int, taskId: String, title: String, text: String): Intent =
        Intent(context, ReminderReceiver::class.java)
            .setAction(action)
            .putExtra(ReminderReceiver.EXTRA_REQUEST_CODE, requestCode)
            .putExtra(ReminderReceiver.EXTRA_TITLE, title)
            .putExtra(ReminderReceiver.EXTRA_TEXT, text)
            .putExtra(ReminderReceiver.EXTRA_ENTITY_ID, taskId)

    private fun beforeCode(taskId: String) = 1_000_000 + (taskId.hashCode() and 0xFFFFF)
    private fun startCode(taskId: String) = 2_000_000 + (taskId.hashCode() and 0xFFFFF)
    private fun dueCode(taskId: String) = 3_000_000 + (taskId.hashCode() and 0xFFFFF)
    private fun habitCode(habitId: String) = 4_000_000 + (habitId.hashCode() and 0xFFFFF)

    fun cancelTask(taskId: String) {
        cancelAlarm(
            beforeCode(taskId),
            ReminderReceiver.intentFor(context, ReminderReceiver.ACTION_TASK_BEFORE, beforeCode(taskId), taskId),
        )
        cancelAlarm(
            startCode(taskId),
            ReminderReceiver.intentFor(context, ReminderReceiver.ACTION_TASK_START, startCode(taskId), taskId),
        )
        cancelAlarm(
            dueCode(taskId),
            ReminderReceiver.intentFor(context, ReminderReceiver.ACTION_TASK_DUE, dueCode(taskId), taskId),
        )
    }

    /** يعيد جدولة تذكيرات مهمة واحدة (قبل البدء، عند البدء، وعند الموعد النهائي). */
    suspend fun rescheduleTask(task: TaskEntity) {
        cancelTask(task.id)
        if (task.deletedAt != null || task.status == TaskStatus.DONE) return
        val now = clock()
        val start = task.startAt
        val leadMinutes = (prefs?.reminderLeadMinutes?.first() ?: DEFAULT_LEAD_MINUTES).coerceIn(0, 24 * 60)
        if (start != null) {
            if (leadMinutes > 0) {
                val beforeAt = start - leadMinutes * 60_000L
                if (beforeAt > now) {
                    val code = beforeCode(task.id)
                    setAlarm(
                        beforeAt, code,
                        taskIntent(
                            ReminderReceiver.ACTION_TASK_BEFORE, code, task.id,
                            task.title, "تبدأ بعد $leadMinutes دقيقة",
                        ),
                    )
                }
            }
            if (start > now) {
                val code = startCode(task.id)
                setAlarm(
                    start, code,
                    taskIntent(ReminderReceiver.ACTION_TASK_START, code, task.id, task.title, "موعد بدء المهمة الآن"),
                )
            }
        }
        val due = task.dueAt
        if (due != null && due > now && due != start) {
            val code = dueCode(task.id)
            setAlarm(
                due, code,
                taskIntent(ReminderReceiver.ACTION_TASK_DUE, code, task.id, task.title, "حان الموعد النهائي للمهمة"),
            )
        }
    }

    // ------------------------------------------------------------------ عادات

    fun cancelHabit(habitId: String) {
        cancelAlarm(
            habitCode(habitId),
            ReminderReceiver.intentFor(context, ReminderReceiver.ACTION_HABIT, habitCode(habitId), habitId),
        )
    }

    /** يجدول تذكير العادة القادم فقط؛ التذكير التالي يُجدول بعد كل إطلاق. */
    suspend fun rescheduleHabit(habit: HabitEntity) {
        cancelHabit(habit.id)
        if (habit.deletedAt != null) return
        val minute = habit.reminderMinuteOfDay ?: return
        if (minute !in 0..1439) return
        val now = clock()
        val nowDate = Formats.toLocalDate(now, zone)
        val time = LocalTime.of(minute / 60, minute % 60)
        for (offset in 0L..8L) {
            val date = nowDate.plusDays(offset)
            if (habit.frequency == HabitFrequency.WEEKLY &&
                !HabitLogic.isScheduled(habit.frequency, habit.daysOfWeek, date)
            ) continue
            val trigger = LocalDateTime.of(date, time).atZone(zone).toInstant().toEpochMilli()
            if (trigger > now) {
                val code = habitCode(habit.id)
                setAlarm(
                    trigger, code,
                    ReminderReceiver.intentFor(context, ReminderReceiver.ACTION_HABIT, code, habit.id),
                )
                return
            }
        }
    }

    suspend fun rescheduleAll(tasks: List<TaskEntity>, habits: List<HabitEntity>) {
        tasks.forEach { rescheduleTask(it) }
        habits.forEach { rescheduleHabit(it) }
    }

    companion object {
        const val DEFAULT_LEAD_MINUTES = 10
    }
}
