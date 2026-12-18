package com.anterago.minttea.data

import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.anterago.minttea.data.local.HabitFrequency
import com.anterago.minttea.data.local.MintTeaDatabase
import com.anterago.minttea.data.local.SyncOp
import com.anterago.minttea.data.local.TaskPriority
import com.anterago.minttea.data.local.TaskStatus
import com.anterago.minttea.domain.HabitLogic
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class RepositoryTest {
    private val zone = ZoneId.of("Asia/Riyadh")
    private lateinit var context: Context
    private lateinit var db: MintTeaDatabase
    private lateinit var repo: MintRepository
    private var now = ms(2026, 12, 17, 8, 0)
    private var idCounter = 0

    private fun ms(y: Int, mo: Int, d: Int, h: Int, mi: Int): Long =
        LocalDateTime.of(y, mo, d, h, mi).atZone(zone).toInstant().toEpochMilli()

    private fun dateMs(y: Int, mo: Int, d: Int, h: Int, mi: Int) = ms(y, mo, d, h, mi)

    @Before fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, MintTeaDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repo = MintRepository(db, zone = zone, clock = { now }, idGen = { "id-${++idCounter}" })
    }

    @After fun tearDown() {
        db.close()
    }

    // 1 + 2 + 3: إنشاء وحفظ وتعديل وحذف
    @Test fun createEditDeleteTask() = runBlocking<Unit> {
        repo.ensureSeedCategories()
        val start = dateMs(2026, 12, 17, 9, 0)
        val task = repo.createTask(
            TaskDraft(
                title = "مراجعة التقرير",
                notes = "ملاحظة",
                priority = TaskPriority.HIGH,
                categoryId = "cat_work",
                startAt = start,
                plannedMinutes = 45,
                dueAt = dateMs(2026, 12, 18, 18, 0),
            )
        )
        assertEquals("مراجعة التقرير", task.title)
        assertEquals(1, repo.observeTasks().first().size)

        now += 60_000
        val updated = repo.updateTask(
            task.id,
            TaskDraft(
                title = "مراجعة التقرير النهائي",
                priority = TaskPriority.MEDIUM,
                startAt = start + 30 * 60_000L,
                plannedMinutes = 60,
            )
        )!!
        assertEquals("مراجعة التقرير النهائي", updated.title)
        assertEquals(TaskPriority.MEDIUM, updated.priority)
        assertEquals(start + 30 * 60_000L, updated.startAt)
        assertEquals(60, updated.plannedMinutes)
        assertTrue(updated.updatedAt > task.updatedAt)
        assertNull(updated.notes)

        repo.deleteTask(task.id)
        assertTrue(repo.observeTasks().first().isEmpty())
        // الحذف ناعم: الصف باقٍ للمزامنة مع علامة deletedAt
        val raw = db.taskDao().getAnyById(task.id)
        assertNotNull(raw)
        assertNotNull(raw!!.deletedAt)
        val pending = repo.pendingSyncEntries()
        assertEquals(SyncOp.DELETE, pending.last().operation)
        assertEquals(task.id, pending.last().entityId)
    }

    @Test fun persistenceSurvivesDatabaseCloseAndReopen() = runBlocking<Unit> {
        val name = "persistence-test.db"
        context.deleteDatabase(name)
        val db1 = Room.databaseBuilder(context, MintTeaDatabase::class.java, name)
            .allowMainThreadQueries().build()
        val repo1 = MintRepository(db1, zone = zone, clock = { now }, idGen = { "p-${++idCounter}" })
        repo1.ensureSeedCategories()
        val created = repo1.createTask(TaskDraft("مهمة دائمة", startAt = dateMs(2026, 12, 17, 9, 0), plannedMinutes = 30))
        db1.close()

        // إعادة فتح قاعدة البيانات من الملف كأن التطبيق أُغلق وأُعيد فتحه
        val db2 = Room.databaseBuilder(context, MintTeaDatabase::class.java, name)
            .allowMainThreadQueries().build()
        val tasks = db2.taskDao().getAllActiveOnce()
        assertEquals(1, tasks.size)
        assertEquals(created.id, tasks[0].id)
        assertEquals("مهمة دائمة", tasks[0].title)
        assertEquals(30, tasks[0].plannedMinutes)
        assertEquals(4, db2.categoryDao().countActive())
        // سجل التغييرات محفوظ أيضًا
        assertTrue(db2.syncDao().getPendingOnce().isNotEmpty())
        db2.close()
        context.deleteDatabase(name)
    }

    // 4: الإكمال وإلغاء الإكمال
    @Test fun completeAndUncomplete() = runBlocking<Unit> {
        val task = repo.createTask(TaskDraft("مهمة"))
        now += 5_000
        val next = repo.setCompleted(task.id, true)
        assertNull(next)
        val done = repo.getTask(task.id)!!
        assertEquals(TaskStatus.DONE, done.status)
        assertEquals(now, done.completedAt)

        repo.setCompleted(task.id, false)
        val reopened = repo.getTask(task.id)!!
        assertEquals(TaskStatus.OPEN, reopened.status)
        assertNull(reopened.completedAt)
    }

    // 5 + 6: وقت النهاية والتكرار
    @Test fun recurringDailyTaskCreatesNextOccurrence() = runBlocking<Unit> {
        val start = dateMs(2026, 12, 17, 9, 0)
        val task = repo.createTask(
            TaskDraft(
                title = "تمرين",
                startAt = start,
                plannedMinutes = 30,
                dueAt = start + 4 * 3600_000L,
                recurrenceRule = "FREQ=DAILY;INTERVAL=1",
            )
        )
        assertNotNull(task.seriesId)
        assertEquals(LocalDate.of(2026, 12, 17).toEpochDay(), task.recurrenceAnchorEpochDay)

        now = dateMs(2026, 12, 17, 10, 0)
        val next = repo.setCompleted(task.id, true)!!
        assertEquals(dateMs(2026, 12, 18, 9, 0), next.startAt)
        assertEquals(dateMs(2026, 12, 18, 13, 0), next.dueAt) // انزياح الموعد النهائي مع البداية
        assertEquals(TaskStatus.OPEN, next.status)
        assertEquals(task.seriesId, next.seriesId)
        assertEquals(task.recurrenceAnchorEpochDay, next.recurrenceAnchorEpochDay)

        // إكمال النسخة التالية ينشئ التي بعدها
        now = dateMs(2026, 12, 18, 11, 0)
        val third = repo.setCompleted(next.id, true)!!
        assertEquals(dateMs(2026, 12, 19, 9, 0), third.startAt)
        assertEquals(next.seriesId, third.seriesId)
        assertEquals(3, repo.observeTasks().first().size)
    }

    @Test fun recurringMonthlyKeepsAnchorAcrossShortMonth() = runBlocking<Unit> {
        val start = dateMs(2026, 1, 31, 9, 0)
        val task = repo.createTask(
            TaskDraft(title = "إيجار", startAt = start, plannedMinutes = 15, recurrenceRule = "FREQ=MONTHLY;INTERVAL=1")
        )
        now = dateMs(2026, 1, 31, 10, 0)
        val feb = repo.setCompleted(task.id, true)!!
        assertEquals(dateMs(2026, 2, 28, 9, 0), feb.startAt)
        now = dateMs(2026, 2, 28, 10, 0)
        val mar = repo.setCompleted(feb.id, true)!!
        assertEquals(dateMs(2026, 3, 31, 9, 0), mar.startAt)
    }

    @Test fun completingOldRecurringTaskSchedulesNextAfterToday() = runBlocking<Unit> {
        val start = dateMs(2026, 12, 10, 9, 0)
        val task = repo.createTask(
            TaskDraft(title = "يومي", startAt = start, plannedMinutes = 10, recurrenceRule = "FREQ=DAILY;INTERVAL=1")
        )
        now = dateMs(2026, 12, 17, 12, 0)
        val next = repo.setCompleted(task.id, true)!!
        assertEquals(dateMs(2026, 12, 18, 9, 0), next.startAt)
    }

    @Test fun weeklyRecurrenceWithDays() = runBlocking<Unit> {
        // 17 ديسمبر 2026 خميس
        val start = dateMs(2026, 12, 17, 9, 0)
        val task = repo.createTask(
            TaskDraft(
                title = "رياضة",
                startAt = start,
                plannedMinutes = 45,
                recurrenceRule = "FREQ=WEEKLY;INTERVAL=1;BYDAY=SU,WE",
            )
        )
        now = dateMs(2026, 12, 17, 10, 0)
        val next = repo.setCompleted(task.id, true)!!
        val nextDate = LocalDate.ofEpochDay(com.anterago.minttea.domain.Formats.toLocalDate(next.startAt!!, zone).toEpochDay())
        assertEquals(DayOfWeek.SUNDAY, nextDate.dayOfWeek)
        assertEquals(LocalDate.of(2026, 12, 20), nextDate)
    }

    // 7: الوقت الفعلي
    @Test fun actualTimeIsAccumulated() = runBlocking<Unit> {
        val task = repo.createTask(TaskDraft("مهمة"))
        repo.addActualSeconds(task.id, 15 * 60)
        val second = repo.addActualSeconds(task.id, 10 * 60)!!
        assertEquals(25 * 60L, second.actualSeconds)
        repo.addActualSeconds(task.id, -100 * 60)
        assertEquals(0L, repo.getTask(task.id)!!.actualSeconds)
    }

    // 8: التعارض وإعادة الجدولة
    @Test fun conflictDetectionAndReschedule() = runBlocking<Unit> {
        val a = repo.createTask(TaskDraft("اجتماع", startAt = dateMs(2026, 12, 17, 9, 0), plannedMinutes = 60))
        val b = repo.createTask(TaskDraft("مكالمة", startAt = dateMs(2026, 12, 17, 9, 30), plannedMinutes = 30))

        assertEquals(listOf(a.id), repo.findConflicts(b.id, b.startAt, b.plannedMinutes).map { it.id })
        assertTrue(repo.findConflicts(b.id, dateMs(2026, 12, 17, 10, 0), 30).isEmpty())
        // بدون وقت بداية أو مدة: لا تعارض
        assertTrue(repo.findConflicts(b.id, null, 30).isEmpty())
        assertTrue(repo.findConflicts(b.id, b.startAt, null).isEmpty())

        val suggestions = repo.suggestReschedule(b.id, b.startAt!!, 30, 3)
        assertEquals(dateMs(2026, 12, 17, 10, 0), suggestions.first())

        repo.rescheduleTask(b.id, suggestions.first())
        assertEquals(dateMs(2026, 12, 17, 10, 0), repo.getTask(b.id)!!.startAt)
        assertTrue(repo.findConflicts(b.id, suggestions.first(), 30).isEmpty())

        // المهام المكتملة لا تتعارض
        repo.setCompleted(a.id, true)
        assertTrue(repo.findConflicts(b.id, dateMs(2026, 12, 17, 9, 15), 30).isEmpty())
    }

    // العادات
    @Test fun habitCreationToggleLogsHistoryAndDelete() = runBlocking<Unit> {
        val habit = repo.createHabit(
            HabitDraft(name = "قراءة", frequency = HabitFrequency.WEEKLY, daysOfWeek = HabitLogic.maskOf(setOf(DayOfWeek.MONDAY)))
        )
        assertEquals(HabitLogic.dayBit(DayOfWeek.MONDAY), habit.daysOfWeek)

        val day = LocalDate.of(2026, 12, 17)
        assertTrue(repo.toggleHabitDone(habit.id, day))
        assertEquals(1, repo.observeHabitLogs().first().size)
        assertEquals(1, repo.observeHabits().first().size)

        // التبديل مجددًا يحذف تسجيل ذلك اليوم
        assertTrue(!repo.toggleHabitDone(habit.id, day))
        assertTrue(repo.observeHabitLogs().first().isEmpty())

        repo.setHabitDone(habit.id, day, true)
        val logs = repo.observeHabitLogs().first()
        assertEquals(1, logs.size)
        assertEquals(day.toEpochDay(), logs[0].epochDay)

        val updated = repo.updateHabit(habit.id, HabitDraft(name = "قراءة يومية", frequency = HabitFrequency.DAILY))!!
        assertEquals("قراءة يومية", updated.name)
        assertEquals(HabitLogic.ALL_DAYS_MASK, updated.daysOfWeek)

        repo.deleteHabit(habit.id)
        assertTrue(repo.observeHabits().first().isEmpty())
        assertNull(repo.getHabit(habit.id))
    }

    // صندوق الأفكار
    @Test fun inboxCrudAndConvertToScheduledTask() = runBlocking<Unit> {
        val idea = repo.createIdea("فكرة مقال", "عن التطبيق")
        val edited = repo.updateIdea(idea.id, "فكرة مقال جديد", "عن التطبيق")!!
        assertEquals("فكرة مقال جديد", edited.text)
        assertNull(edited.convertedTaskId)

        val start = dateMs(2026, 12, 18, 10, 0)
        val task = repo.convertIdeaToTask(
            idea.id,
            TaskDraft(title = "", startAt = start, plannedMinutes = 60, priority = TaskPriority.MEDIUM),
        )!!
        assertEquals("فكرة مقال جديد", task.title) // العنوان يرث نص الفكرة
        assertEquals("عن التطبيق", task.notes)
        assertEquals(start, task.startAt)
        val convertedIdea = repo.getIdea(idea.id)!!
        assertEquals(task.id, convertedIdea.convertedTaskId)
        assertNotNull(convertedIdea.convertedAt)

        // فكرة أخرى تُحذف
        val idea2 = repo.createIdea("فكرة للحذف")
        repo.deleteIdea(idea2.id)
        assertEquals(1, repo.observeIdeas().first().size)
        assertNull(repo.getIdea(idea2.id))
    }

    // الروتين اليومي
    @Test fun routineAppliesOnceAndUpdatesExistingTasks() = runBlocking<Unit> {
        val item = repo.createRoutineItem(RoutineDraft("إفطار وقراءة", 7 * 60, 30))
        val date = LocalDate.of(2026, 12, 17)
        assertEquals(1, repo.applyRoutineForDate(date))
        val tasks = repo.observeTasks().first()
        assertEquals(1, tasks.size)
        assertEquals("إفطار وقراءة", tasks[0].title)
        assertEquals(dateMs(2026, 12, 17, 7, 0), tasks[0].startAt)
        assertEquals(30, tasks[0].plannedMinutes)

        // التطبيق مرة أخرى لا يكرر المهام
        assertEquals(0, repo.applyRoutineForDate(date))
        assertEquals(1, repo.observeTasks().first().size)

        // تعديل البند يحدّث المهمة الموجودة في نفس اليوم
        now += 1_000
        repo.updateRoutineItem(item.id, RoutineDraft("إفطار وقراءة الصباح", 7 * 60 + 15, 45))
        assertEquals(0, repo.applyRoutineForDate(date))
        val updatedTasks = repo.observeTasks().first()
        assertEquals(1, updatedTasks.size)
        assertEquals("إفطار وقراءة الصباح", updatedTasks[0].title)
        assertEquals(dateMs(2026, 12, 17, 7, 15), updatedTasks[0].startAt)
        assertEquals(45, updatedTasks[0].plannedMinutes)

        // يوم آخر يُنشئ مهمة جديدة
        assertEquals(1, repo.applyRoutineForDate(LocalDate.of(2026, 12, 18)))
        assertEquals(2, repo.observeTasks().first().size)
    }

    @Test fun routineRespectsWeeklyDaysAndDisabled() = runBlocking<Unit> {
        val mondayOnly = HabitLogic.maskOf(setOf(DayOfWeek.MONDAY))
        repo.createRoutineItem(RoutineDraft("اثنين فقط", 8 * 60, 20, daysOfWeek = mondayOnly))
        repo.createRoutineItem(RoutineDraft("معطّل", 9 * 60, 20, daysOfWeek = HabitLogic.ALL_DAYS_MASK, enabled = false))
        // 17 ديسمبر 2026 خميس
        assertEquals(0, repo.applyRoutineForDate(LocalDate.of(2026, 12, 17)))
        // 21 ديسمبر 2026 اثنين
        assertEquals(1, repo.applyRoutineForDate(LocalDate.of(2026, 12, 21)))
    }

    @Test fun categoriesSeedAndCustomCategory() = runBlocking<Unit> {
        repo.ensureSeedCategories()
        repo.ensureSeedCategories()
        assertEquals(4, repo.getCategoriesOnce().size)
        val custom = repo.createCategory("مشروع", 0xFF6B4FA0)
        assertEquals("مشروع", custom.name)
        assertEquals(5, repo.observeCategories().first().size)
    }

    @Test fun outboxMarksSynced() = runBlocking<Unit> {
        repo.createTask(TaskDraft("أ"))
        repo.createIdea("ب")
        val pending = repo.pendingSyncEntries()
        assertEquals(2, pending.size)
        assertEquals(2, repo.observePendingSyncCount().first())
        repo.markSynced(pending.map { it.id })
        assertTrue(repo.pendingSyncEntries().isEmpty())
        assertEquals(0, repo.observePendingSyncCount().first())
    }

    @Test fun validationRejectsBadInput() = runBlocking<Unit> {
        val results = mutableListOf<String>()
        for (block in listOf<suspend () -> Unit>(
            { repo.createTask(TaskDraft("  ")) },
            { repo.createTask(TaskDraft("متكررة بلا وقت", recurrenceRule = "FREQ=DAILY")) },
            { repo.createTask(TaskDraft("قاعدة خاطئة", startAt = now, recurrenceRule = "FREQ=NOPE")) },
            { repo.createHabit(HabitDraft(" ")) },
            { repo.createIdea("   ") },
        )) {
            try {
                block()
                results += "NO_ERROR"
            } catch (e: IllegalArgumentException) {
                results += "REJECTED"
            }
        }
        assertEquals(List(5) { "REJECTED" }, results)
        assertTrue(repo.observeTasks().first().isEmpty())
    }
}
