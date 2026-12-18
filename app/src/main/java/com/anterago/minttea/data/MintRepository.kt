package com.anterago.minttea.data

import androidx.room.withTransaction
import com.anterago.minttea.data.local.CategoryEntity
import com.anterago.minttea.data.local.HabitEntity
import com.anterago.minttea.data.local.HabitFrequency
import com.anterago.minttea.data.local.HabitLogEntity
import com.anterago.minttea.data.local.InboxIdeaEntity
import com.anterago.minttea.data.local.MintTeaDatabase
import com.anterago.minttea.data.local.RoutineItemEntity
import com.anterago.minttea.data.local.SyncOp
import com.anterago.minttea.data.local.SyncOutboxEntity
import com.anterago.minttea.data.local.TaskEntity
import com.anterago.minttea.data.local.TaskPriority
import com.anterago.minttea.data.local.TaskStatus
import com.anterago.minttea.domain.Formats
import com.anterago.minttea.domain.HabitLogic
import com.anterago.minttea.domain.RecurrenceRule
import com.anterago.minttea.domain.Schedule
import com.anterago.minttea.domain.ScheduleItem
import com.anterago.minttea.service.ReminderScheduler
import kotlinx.coroutines.flow.Flow
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.util.UUID

data class TaskDraft(
    val title: String,
    val notes: String? = null,
    val priority: TaskPriority = TaskPriority.NONE,
    val categoryId: String? = null,
    val startAt: Long? = null,
    val plannedMinutes: Int? = null,
    val dueAt: Long? = null,
    val recurrenceRule: String? = null,
)

data class HabitDraft(
    val name: String,
    val notes: String? = null,
    val frequency: HabitFrequency = HabitFrequency.DAILY,
    val daysOfWeek: Int = HabitLogic.ALL_DAYS_MASK,
    val reminderMinuteOfDay: Int? = null,
)

data class RoutineDraft(
    val title: String,
    val startMinuteOfDay: Int,
    val plannedMinutes: Int,
    val daysOfWeek: Int = HabitLogic.ALL_DAYS_MASK,
    val enabled: Boolean = true,
)

/**
 * مستودع واحد لكل البيانات المحلية. كل تعديل يُكتب في معاملة مع سجل في sync_outbox
 * حتى تصبح المزامنة لاحقًا ممكنة دون تغيير الواجهات.
 */
class MintRepository(
    private val db: MintTeaDatabase,
    private val zone: ZoneId = ZoneId.systemDefault(),
    private val clock: () -> Long = System::currentTimeMillis,
    private val idGen: () -> String = { UUID.randomUUID().toString() },
) {
    var reminders: ReminderScheduler? = null

    private val taskDao = db.taskDao()
    private val categoryDao = db.categoryDao()
    private val habitDao = db.habitDao()
    private val habitLogDao = db.habitLogDao()
    private val inboxDao = db.inboxDao()
    private val routineDao = db.routineDao()
    private val syncDao = db.syncDao()

    private suspend fun logChange(entityType: String, entityId: String, op: SyncOp, at: Long) {
        syncDao.insert(SyncOutboxEntity(entityType = entityType, entityId = entityId, operation = op, changedAt = at))
    }

    // ---------------------------------------------------------------- تصنيفات

    suspend fun ensureSeedCategories() {
        if (categoryDao.countActive() > 0) return
        val t = clock()
        categoryDao.insertIgnore(
            listOf(
                CategoryEntity("cat_work", "عمل", 0xFF2E6B4F, t, t),
                CategoryEntity("cat_study", "دراسة", 0xFF3B6EA5, t, t),
                CategoryEntity("cat_personal", "شخصي", 0xFF8A6D3B, t, t),
                CategoryEntity("cat_health", "صحة", 0xFFB0533C, t, t),
            )
        )
    }

    fun observeCategories(): Flow<List<CategoryEntity>> = categoryDao.observeActive()
    suspend fun getCategoriesOnce(): List<CategoryEntity> = categoryDao.getActiveOnce()

    suspend fun createCategory(name: String, colorArgb: Long): CategoryEntity {
        val clean = name.trim()
        require(clean.isNotEmpty()) { "اسم التصنيف مطلوب" }
        val t = clock()
        val entity = CategoryEntity(id = idGen(), name = clean, colorArgb = colorArgb, createdAt = t, updatedAt = t)
        db.withTransaction {
            categoryDao.insert(entity)
            logChange(TYPE_CATEGORY, entity.id, SyncOp.UPSERT, t)
        }
        return entity
    }

    // ------------------------------------------------------------------- مهام

    fun observeTasks(): Flow<List<TaskEntity>> = taskDao.observeActive()
    fun observeAllTasksFlat(): Flow<List<TaskEntity>> = taskDao.observeAllFlat()
    fun observeTask(id: String): Flow<TaskEntity?> = taskDao.observeById(id)
    suspend fun getTask(id: String): TaskEntity? = taskDao.getById(id)
    suspend fun getActiveTasksOnce(): List<TaskEntity> = taskDao.getAllActiveOnce()

    private fun validateTaskDraft(draft: TaskDraft) {
        require(draft.title.isNotBlank()) { "عنوان المهمة مطلوب" }
        if (draft.plannedMinutes != null && draft.plannedMinutes < 0) {
            require(false) { "المدة لا تكون سالبة" }
        }
        if (!draft.recurrenceRule.isNullOrBlank()) {
            require(draft.startAt != null) { "المهمة المتكررة تحتاج وقت بداية" }
            require(RecurrenceRule.parse(draft.recurrenceRule) != null) { "قاعدة التكرار غير صالحة" }
        }
    }

    private fun cleanMinutes(value: Int?): Int? = value?.takeIf { it > 0 }

    private fun anchorEpochDay(startAt: Long?): Long? =
        startAt?.let { Instant.ofEpochMilli(it).atZone(zone).toLocalDate().toEpochDay() }

    suspend fun createTask(draft: TaskDraft): TaskEntity {
        validateTaskDraft(draft)
        val t = clock()
        val rule = draft.recurrenceRule?.takeIf { it.isNotBlank() }
        val entity = TaskEntity(
            id = idGen(),
            title = draft.title.trim(),
            createdAt = t,
            updatedAt = t,
            notes = draft.notes?.trim()?.takeIf { it.isNotEmpty() },
            priority = draft.priority,
            categoryId = draft.categoryId,
            startAt = draft.startAt,
            plannedMinutes = cleanMinutes(draft.plannedMinutes),
            dueAt = draft.dueAt,
            recurrenceRule = rule,
            recurrenceTimeZone = if (rule != null) zone.id else null,
            recurrenceAnchorEpochDay = if (rule != null) anchorEpochDay(draft.startAt) else null,
            seriesId = if (rule != null) idGen() else null,
        )
        db.withTransaction {
            taskDao.insert(entity)
            logChange(TYPE_TASK, entity.id, SyncOp.UPSERT, t)
        }
        reminders?.rescheduleTask(entity)
        return entity
    }

    /** يعدّل المهمة مع الحفاظ على حالتها والوقت الفعلي وسلسلة التكرار. */
    suspend fun updateTask(id: String, draft: TaskDraft): TaskEntity? {
        validateTaskDraft(draft)
        val existing = taskDao.getById(id) ?: return null
        val t = clock()
        val rule = draft.recurrenceRule?.takeIf { it.isNotBlank() }
        val ruleChanged = rule != existing.recurrenceRule
        val updated = existing.copy(
            title = draft.title.trim(),
            notes = draft.notes?.trim()?.takeIf { it.isNotEmpty() },
            priority = draft.priority,
            categoryId = draft.categoryId,
            startAt = draft.startAt,
            plannedMinutes = cleanMinutes(draft.plannedMinutes),
            dueAt = draft.dueAt,
            recurrenceRule = rule,
            recurrenceTimeZone = if (rule != null) zone.id else null,
            recurrenceAnchorEpochDay = when {
                rule == null -> null
                ruleChanged || existing.recurrenceAnchorEpochDay == null -> anchorEpochDay(draft.startAt)
                else -> existing.recurrenceAnchorEpochDay
            },
            seriesId = when {
                rule == null -> null
                existing.seriesId != null -> existing.seriesId
                else -> idGen()
            },
            updatedAt = t,
        )
        db.withTransaction {
            taskDao.update(updated)
            logChange(TYPE_TASK, id, SyncOp.UPSERT, t)
        }
        reminders?.rescheduleTask(updated)
        return updated
    }

    suspend fun deleteTask(id: String) {
        val existing = taskDao.getById(id) ?: return
        val t = clock()
        val now = t
        db.withTransaction {
            taskDao.softDelete(id, now)
            logChange(TYPE_TASK, id, SyncOp.DELETE, t)
        }
        reminders?.cancelTask(existing.id)
    }

    /**
     * يكمل المهمة أو يلغي إكمالها. عند إكمال مهمة متكررة يُنشئ النسخة التالية
     * ويعيدها (أو null إن لم توجد نسخة تالية).
     */
    suspend fun setCompleted(id: String, completed: Boolean): TaskEntity? {
        val existing = taskDao.getById(id) ?: return null
        val t = clock()
        if (!completed) {
            if (existing.status != TaskStatus.DONE) return null
            val reopened = existing.copy(status = TaskStatus.OPEN, completedAt = null, updatedAt = t)
            db.withTransaction {
                taskDao.update(reopened)
                logChange(TYPE_TASK, id, SyncOp.UPSERT, t)
            }
            reminders?.rescheduleTask(reopened)
            return null
        }
        if (existing.status == TaskStatus.DONE) return null
        val done = existing.copy(status = TaskStatus.DONE, completedAt = t, updatedAt = t)

        var next: TaskEntity? = null
        val rule = RecurrenceRule.parse(existing.recurrenceRule)
        val start = existing.startAt
        if (rule != null && start != null) {
            val startDate = Formats.toLocalDate(start, zone)
            val anchor = LocalDate.ofEpochDay(existing.recurrenceAnchorEpochDay ?: startDate.toEpochDay())
            val today = Formats.toLocalDate(t, zone)
            val after = if (today.isAfter(startDate)) today else startDate
            val nextDate = rule.nextDate(anchor, after)
            if (nextDate != null) {
                val time = Formats.toLocalDateTime(start, zone).toLocalTime()
                val nextStart = Formats.toMillis(LocalDateTime.of(nextDate, time), zone)
                next = existing.copy(
                    id = idGen(),
                    createdAt = t,
                    updatedAt = t,
                    status = TaskStatus.OPEN,
                    completedAt = null,
                    startAt = nextStart,
                    dueAt = existing.dueAt?.let { nextStart + (it - start) },
                    actualSeconds = 0L,
                    recurrenceAnchorEpochDay = anchor.toEpochDay(),
                    seriesId = existing.seriesId ?: idGen(),
                )
            }
        }
        db.withTransaction {
            taskDao.update(done)
            logChange(TYPE_TASK, id, SyncOp.UPSERT, t)
            if (next != null) {
                taskDao.insert(next)
                logChange(TYPE_TASK, next.id, SyncOp.UPSERT, t)
            }
        }
        reminders?.cancelTask(done.id)
        if (next != null) reminders?.rescheduleTask(next)
        return next
    }

    /** يضيف وقتًا فعليًا مسجّلًا (بالثواني) إلى المهمة. */
    suspend fun addActualSeconds(id: String, seconds: Long): TaskEntity? {
        val existing = taskDao.getById(id) ?: return null
        if (seconds == 0L) return existing
        val t = clock()
        val updated = existing.copy(
            actualSeconds = (existing.actualSeconds + seconds).coerceAtLeast(0L),
            updatedAt = t,
        )
        db.withTransaction {
            taskDao.update(updated)
            logChange(TYPE_TASK, id, SyncOp.UPSERT, t)
        }
        return updated
    }

    private fun slotOf(task: TaskEntity): ScheduleItem? {
        val start = task.startAt ?: return null
        val end = Schedule.endAt(start, task.plannedMinutes) ?: return null
        return ScheduleItem(task.id, start, end, task.title)
    }

    /** المهام النشطة التي تتقاطع مع الوقت المقترح. */
    suspend fun findConflicts(taskId: String?, startAt: Long?, plannedMinutes: Int?): List<TaskEntity> {
        if (startAt == null) return emptyList()
        val end = Schedule.endAt(startAt, plannedMinutes) ?: return emptyList()
        val candidate = ScheduleItem(taskId ?: "", startAt, end)
        val tasks = taskDao.getAllActiveOnce()
            .filter { it.id != taskId && it.status != TaskStatus.DONE }
            .mapNotNull { task -> slotOf(task)?.let { it to task } }
        val conflicting = Schedule.findConflicts(candidate, tasks.map { it.first }).map { it.id }.toSet()
        return tasks.filter { it.first.id in conflicting }.map { it.second }.sortedBy { it.startAt }
    }

    /** أقرب أوقات بديلة متاحة لنفس المدة. */
    suspend fun suggestReschedule(taskId: String?, startAt: Long, plannedMinutes: Int, count: Int = 3): List<Long> {
        if (plannedMinutes <= 0) return emptyList()
        val others = taskDao.getAllActiveOnce()
            .filter { it.id != taskId && it.status != TaskStatus.DONE }
            .mapNotNull { slotOf(it) }
        return Schedule.suggestSlots(startAt, plannedMinutes, others, count)
    }

    suspend fun rescheduleTask(id: String, newStartAt: Long): TaskEntity? {
        val existing = taskDao.getById(id) ?: return null
        val t = clock()
        val updated = existing.copy(startAt = newStartAt, updatedAt = t)
        db.withTransaction {
            taskDao.update(updated)
            logChange(TYPE_TASK, id, SyncOp.UPSERT, t)
        }
        reminders?.rescheduleTask(updated)
        return updated
    }

    // ------------------------------------------------------------------ عادات

    fun observeHabits(): Flow<List<HabitEntity>> = habitDao.observeActive()
    fun observeHabitLogs(): Flow<List<HabitLogEntity>> = habitLogDao.observeAll()
    suspend fun getHabit(id: String): HabitEntity? = habitDao.getById(id)

    private fun cleanDaysMask(mask: Int): Int = mask and HabitLogic.ALL_DAYS_MASK

    suspend fun createHabit(draft: HabitDraft): HabitEntity {
        require(draft.name.isNotBlank()) { "اسم العادة مطلوب" }
        val t = clock()
        val entity = HabitEntity(
            id = idGen(),
            name = draft.name.trim(),
            notes = draft.notes?.trim()?.takeIf { it.isNotEmpty() },
            frequency = draft.frequency,
            daysOfWeek = cleanDaysMask(draft.daysOfWeek).let { if (draft.frequency == HabitFrequency.DAILY) HabitLogic.ALL_DAYS_MASK else it },
            reminderMinuteOfDay = draft.reminderMinuteOfDay?.takeIf { it in 0..1439 },
            createdAt = t,
            updatedAt = t,
        )
        db.withTransaction {
            habitDao.insert(entity)
            logChange(TYPE_HABIT, entity.id, SyncOp.UPSERT, t)
        }
        reminders?.rescheduleHabit(entity)
        return entity
    }

    suspend fun updateHabit(id: String, draft: HabitDraft): HabitEntity? {
        require(draft.name.isNotBlank()) { "اسم العادة مطلوب" }
        val existing = habitDao.getById(id) ?: return null
        val t = clock()
        val updated = existing.copy(
            name = draft.name.trim(),
            notes = draft.notes?.trim()?.takeIf { it.isNotEmpty() },
            frequency = draft.frequency,
            daysOfWeek = cleanDaysMask(draft.daysOfWeek).let { if (draft.frequency == HabitFrequency.DAILY) HabitLogic.ALL_DAYS_MASK else it },
            reminderMinuteOfDay = draft.reminderMinuteOfDay?.takeIf { it in 0..1439 },
            updatedAt = t,
        )
        db.withTransaction {
            habitDao.update(updated)
            logChange(TYPE_HABIT, id, SyncOp.UPSERT, t)
        }
        reminders?.rescheduleHabit(updated)
        return updated
    }

    suspend fun deleteHabit(id: String) {
        val existing = habitDao.getById(id) ?: return
        val t = clock()
        db.withTransaction {
            habitDao.softDelete(id, t)
            logChange(TYPE_HABIT, id, SyncOp.DELETE, t)
        }
        reminders?.cancelHabit(existing.id)
    }

    /** يسجّل إنجاز العادة في يوم معيّن أو يلغيه. يعيد الحالة الجديدة. */
    suspend fun setHabitDone(habitId: String, date: LocalDate, done: Boolean): Boolean {
        val t = clock()
        val epochDay = date.toEpochDay()
        val logId = "$habitId:$epochDay"
        db.withTransaction {
            if (done) {
                habitLogDao.insert(HabitLogEntity(habitId = habitId, epochDay = epochDay, completedAt = t))
                logChange(TYPE_HABIT_LOG, logId, SyncOp.UPSERT, t)
            } else {
                habitLogDao.delete(habitId, epochDay)
                logChange(TYPE_HABIT_LOG, logId, SyncOp.DELETE, t)
            }
        }
        return done
    }

    suspend fun toggleHabitDone(habitId: String, date: LocalDate): Boolean {
        val existing = habitLogDao.get(habitId, date.toEpochDay())
        return setHabitDone(habitId, date, existing == null)
    }

    // ------------------------------------------------------------- صندوق الأفكار

    fun observeIdeas(): Flow<List<InboxIdeaEntity>> = inboxDao.observeActive()
    suspend fun getIdea(id: String): InboxIdeaEntity? = inboxDao.getById(id)

    suspend fun createIdea(text: String, notes: String? = null): InboxIdeaEntity {
        val clean = text.trim()
        require(clean.isNotEmpty()) { "نص الفكرة مطلوب" }
        val t = clock()
        val idea = InboxIdeaEntity(
            id = idGen(),
            text = clean,
            notes = notes?.trim()?.takeIf { it.isNotEmpty() },
            createdAt = t,
            updatedAt = t,
        )
        db.withTransaction {
            inboxDao.insert(idea)
            logChange(TYPE_IDEA, idea.id, SyncOp.UPSERT, t)
        }
        return idea
    }

    suspend fun updateIdea(id: String, text: String, notes: String? = null): InboxIdeaEntity? {
        val existing = inboxDao.getById(id) ?: return null
        val clean = text.trim()
        require(clean.isNotEmpty()) { "نص الفكرة مطلوب" }
        val t = clock()
        val updated = existing.copy(
            text = clean,
            notes = notes?.trim()?.takeIf { it.isNotEmpty() },
            updatedAt = t,
        )
        db.withTransaction {
            inboxDao.update(updated)
            logChange(TYPE_IDEA, id, SyncOp.UPSERT, t)
        }
        return updated
    }

    suspend fun deleteIdea(id: String) {
        val existing = inboxDao.getById(id) ?: return
        val t = clock()
        db.withTransaction {
            inboxDao.softDelete(id, t)
            logChange(TYPE_IDEA, id, SyncOp.DELETE, t)
        }
    }

    /** يحوّل الفكرة إلى مهمة مجدولة ويربط الفكرة بالمهمة الجديدة. */
    suspend fun convertIdeaToTask(ideaId: String, draft: TaskDraft): TaskEntity? {
        val idea = inboxDao.getById(ideaId) ?: return null
        val task = createTask(
            draft.copy(
                title = draft.title.ifBlank { idea.text },
                notes = draft.notes ?: idea.notes,
            )
        )
        val t = clock()
        val updatedIdea = idea.copy(
            convertedTaskId = task.id,
            convertedAt = t,
            updatedAt = t,
        )
        db.withTransaction {
            inboxDao.update(updatedIdea)
            logChange(TYPE_IDEA, ideaId, SyncOp.UPSERT, t)
        }
        return task
    }

    // ------------------------------------------------------------ الروتين اليومي

    fun observeRoutineItems(): Flow<List<RoutineItemEntity>> = routineDao.observeActive()

    suspend fun createRoutineItem(draft: RoutineDraft): RoutineItemEntity {
        require(draft.title.isNotBlank()) { "عنوان البند مطلوب" }
        val t = clock()
        val item = RoutineItemEntity(
            id = idGen(),
            title = draft.title.trim(),
            startMinuteOfDay = draft.startMinuteOfDay.coerceIn(0, 1439),
            plannedMinutes = draft.plannedMinutes.coerceAtLeast(0),
            daysOfWeek = cleanDaysMask(draft.daysOfWeek),
            enabled = draft.enabled,
            createdAt = t,
            updatedAt = t,
        )
        db.withTransaction {
            routineDao.insert(item)
            logChange(TYPE_ROUTINE, item.id, SyncOp.UPSERT, t)
        }
        return item
    }

    suspend fun updateRoutineItem(id: String, draft: RoutineDraft): RoutineItemEntity? {
        require(draft.title.isNotBlank()) { "عنوان البند مطلوب" }
        val existing = routineDao.getById(id) ?: return null
        val t = clock()
        val updated = existing.copy(
            title = draft.title.trim(),
            startMinuteOfDay = draft.startMinuteOfDay.coerceIn(0, 1439),
            plannedMinutes = draft.plannedMinutes.coerceAtLeast(0),
            daysOfWeek = cleanDaysMask(draft.daysOfWeek),
            enabled = draft.enabled,
            updatedAt = t,
        )
        db.withTransaction {
            routineDao.update(updated)
            logChange(TYPE_ROUTINE, id, SyncOp.UPSERT, t)
        }
        return updated
    }

    suspend fun deleteRoutineItem(id: String) {
        val existing = routineDao.getById(id) ?: return
        val t = clock()
        db.withTransaction {
            routineDao.softDelete(id, t)
            logChange(TYPE_ROUTINE, id, SyncOp.DELETE, t)
        }
    }

    /**
     * ينشئ مهام [date] من بنود الروتين المفعّلة في ذلك اليوم. إن وُجدت مهمة سابقة
     * لنفس البند في نفس اليوم تُحدَّث بدل تكرارها. يعيد عدد المهام المُنشأة.
     */
    suspend fun applyRoutineForDate(date: LocalDate): Int {
        val items = routineDao.getActiveOnce().filter {
            it.enabled && HabitLogic.isScheduled(HabitFrequency.WEEKLY, it.daysOfWeek, date)
        }
        if (items.isEmpty()) return 0
        val dayStart = date.atStartOfDay(zone).toInstant().toEpochMilli()
        val dayEnd = date.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        var created = 0
        val changed = mutableListOf<TaskEntity>()
        for (item in items) {
            val startAt = dayStart + item.startMinuteOfDay * 60_000L
            val existing = taskDao.findRoutineTask(item.id, dayStart, dayEnd)
            val t = clock()
            if (existing == null) {
                val task = TaskEntity(
                    id = idGen(),
                    title = item.title,
                    createdAt = t,
                    updatedAt = t,
                    startAt = startAt,
                    plannedMinutes = cleanMinutes(item.plannedMinutes),
                    routineItemId = item.id,
                )
                db.withTransaction {
                    taskDao.insert(task)
                    logChange(TYPE_TASK, task.id, SyncOp.UPSERT, t)
                }
                changed += task
                created++
            } else if (existing.status == TaskStatus.OPEN &&
                (existing.startAt != startAt || existing.plannedMinutes != cleanMinutes(item.plannedMinutes) || existing.title != item.title)
            ) {
                val updated = existing.copy(
                    title = item.title,
                    startAt = startAt,
                    plannedMinutes = cleanMinutes(item.plannedMinutes),
                    updatedAt = t,
                )
                db.withTransaction {
                    taskDao.update(updated)
                    logChange(TYPE_TASK, updated.id, SyncOp.UPSERT, t)
                }
                changed += updated
            }
        }
        changed.forEach { reminders?.rescheduleTask(it) }
        return created
    }

    // -------------------------------------------------------- المزامنة والإشعارات

    fun observePendingSyncCount(): Flow<Int> = syncDao.observePendingCount()
    suspend fun pendingSyncEntries(): List<SyncOutboxEntity> = syncDao.getPendingOnce()
    suspend fun markSynced(ids: List<Long>) {
        if (ids.isNotEmpty()) syncDao.markSynced(ids, clock())
    }

    /** يعيد ضبط كل تذكيرات المهام والعادات (عند الإقلاع وتغيير الإعدادات). */
    suspend fun resyncReminders() {
        val scheduler = reminders ?: return
        scheduler.rescheduleAll(taskDao.getAllActiveOnce(), habitDao.getActiveOnce())
    }

    companion object {
        const val TYPE_TASK = "task"
        const val TYPE_CATEGORY = "category"
        const val TYPE_HABIT = "habit"
        const val TYPE_HABIT_LOG = "habit_log"
        const val TYPE_IDEA = "idea"
        const val TYPE_ROUTINE = "routine_item"
    }
}
