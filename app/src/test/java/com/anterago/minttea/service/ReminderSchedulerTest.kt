package com.anterago.minttea.service

import android.app.AlarmManager
import android.app.Application
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.anterago.minttea.data.MintRepository
import com.anterago.minttea.data.TaskDraft
import com.anterago.minttea.data.local.HabitEntity
import com.anterago.minttea.data.local.HabitFrequency
import com.anterago.minttea.data.local.MintTeaDatabase
import com.anterago.minttea.data.local.TaskEntity
import com.anterago.minttea.domain.HabitLogic
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.DayOfWeek
import java.time.LocalDateTime
import java.time.ZoneId

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class ReminderSchedulerTest {
    private val zone = ZoneId.of("Asia/Riyadh")
    private lateinit var context: Context
    private lateinit var alarmManager: AlarmManager

    private fun ms(y: Int, mo: Int, d: Int, h: Int, mi: Int): Long =
        LocalDateTime.of(y, mo, d, h, mi).atZone(zone).toInstant().toEpochMilli()

    @Before fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        alarmManager = context.getSystemService(AlarmManager::class.java)
    }

    @Test fun taskSchedulesBeforeStartStartAndDueAlarms() = runBlocking {
        val now = ms(2026, 12, 17, 8, 0)
        val start = ms(2026, 12, 17, 9, 0)
        val due = ms(2026, 12, 17, 12, 0)
        val scheduler = ReminderScheduler(context, prefs = null, zone = zone, clock = { now })
        val task = TaskEntity(
            id = "task-1", title = "اجتماع", createdAt = now, updatedAt = now,
            startAt = start, plannedMinutes = 60, dueAt = due,
        )
        scheduler.rescheduleTask(task)

        val triggers = shadowOf(alarmManager).scheduledAlarms.map { it.triggerAtTime }.sorted()
        assertEquals(listOf(start - 10 * 60_000L, start, due).sorted(), triggers)
        assertEquals(3, triggers.size)

        scheduler.cancelTask(task.id)
        assertTrue(shadowOf(alarmManager).scheduledAlarms.isEmpty())
    }

    @Test fun completedAndPastTasksScheduleNothing() = runBlocking {
        val now = ms(2026, 12, 17, 8, 0)
        val scheduler = ReminderScheduler(context, prefs = null, zone = zone, clock = { now })
        val past = TaskEntity(
            id = "past", title = "قديمة", createdAt = now, updatedAt = now,
            startAt = now - 3600_000L, plannedMinutes = 30,
        )
        scheduler.rescheduleTask(past)
        assertTrue(shadowOf(alarmManager).scheduledAlarms.isEmpty())

        val done = TaskEntity(
            id = "done", title = "منتهية", createdAt = now, updatedAt = now,
            startAt = now + 3600_000L, plannedMinutes = 30,
            status = com.anterago.minttea.data.local.TaskStatus.DONE,
        )
        scheduler.rescheduleTask(done)
        assertTrue(shadowOf(alarmManager).scheduledAlarms.isEmpty())
    }

    @Test fun habitReminderSchedulesNextScheduledDay() = runBlocking {
        // 17 ديسمبر 2026 = الخميس، الساعة 08:00
        val now = ms(2026, 12, 17, 8, 0)
        val scheduler = ReminderScheduler(context, prefs = null, zone = zone, clock = { now })
        val mondayOnly = HabitLogic.maskOf(setOf(DayOfWeek.MONDAY))
        val habit = HabitEntity(
            id = "habit-1", name = "قراءة", createdAt = now, updatedAt = now,
            frequency = HabitFrequency.WEEKLY, daysOfWeek = mondayOnly,
            reminderMinuteOfDay = 10 * 60, // 10:00
        )
        scheduler.rescheduleHabit(habit)
        val triggers = shadowOf(alarmManager).scheduledAlarms.map { it.triggerAtTime }
        assertEquals(listOf(ms(2026, 12, 21, 10, 0)), triggers)

        // عادة يومية: تذكير اليوم نفسه إذا لم يفت وقته
        val daily = habit.copy(id = "habit-2", frequency = HabitFrequency.DAILY, daysOfWeek = HabitLogic.ALL_DAYS_MASK)
        scheduler.rescheduleHabit(daily)
        val all = shadowOf(alarmManager).scheduledAlarms.map { it.triggerAtTime }.sorted()
        assertEquals(listOf(ms(2026, 12, 17, 10, 0), ms(2026, 12, 21, 10, 0)).sorted(), all)

        scheduler.cancelHabit("habit-2")
        assertEquals(listOf(ms(2026, 12, 21, 10, 0)), shadowOf(alarmManager).scheduledAlarms.map { it.triggerAtTime })
    }

    @Test fun repositoryIntegratesReminderScheduling() = runBlocking {
        val now = ms(2026, 12, 17, 8, 0)
        val db = Room.inMemoryDatabaseBuilder(context, MintTeaDatabase::class.java)
            .allowMainThreadQueries().build()
        try {
            val scheduler = ReminderScheduler(context, prefs = null, zone = zone, clock = { now })
            val repo = MintRepository(db, zone = zone, clock = { now }, idGen = { "r-1" })
            repo.reminders = scheduler

            val task = repo.createTask(
                TaskDraft(title = "مهمة", startAt = ms(2026, 12, 17, 9, 0), plannedMinutes = 30)
            )
            assertTrue(shadowOf(alarmManager).scheduledAlarms.isNotEmpty())

            repo.setCompleted(task.id, true)
            assertTrue(shadowOf(alarmManager).scheduledAlarms.isEmpty())

            repo.setCompleted(task.id, false)
            assertTrue(shadowOf(alarmManager).scheduledAlarms.isNotEmpty())

            repo.deleteTask(task.id)
            assertTrue(shadowOf(alarmManager).scheduledAlarms.isEmpty())
        } finally {
            db.close()
        }
    }

    @Test fun taskReminderBroadcastPostsNotification() {
        val nm = context.getSystemService(NotificationManager::class.java)
        val id = 2_123_456
        val intent = Intent(context, ReminderReceiver::class.java)
            .setAction(ReminderReceiver.ACTION_TASK_START)
            .putExtra(ReminderReceiver.EXTRA_REQUEST_CODE, id)
            .putExtra(ReminderReceiver.EXTRA_TITLE, "اجتماع")
            .putExtra(ReminderReceiver.EXTRA_TEXT, "موعد بدء المهمة الآن")
        ReminderReceiver().onReceive(context, intent)
        assertNotNull(shadowOf(nm).getNotification(id))
        assertEquals(1, shadowOf(nm).allNotifications.size)
    }
}
