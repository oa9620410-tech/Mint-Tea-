package com.anterago.minttea.data.local

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

enum class TaskStatus { OPEN, IN_PROGRESS, DONE }
enum class TaskPriority { NONE, LOW, MEDIUM, HIGH }
enum class FocusSessionStatus { RUNNING, COMPLETED, CANCELLED }
enum class HabitFrequency { DAILY, WEEKLY }
enum class SyncOp { UPSERT, DELETE }

@Entity(
    tableName = "categories",
    indices = [Index("deletedAt")],
)
data class CategoryEntity(
    @PrimaryKey val id: String,
    val name: String,
    val colorArgb: Long,
    val createdAt: Long,
    val updatedAt: Long,
    val deletedAt: Long? = null,
)

@Entity(
    tableName = "tasks",
    foreignKeys = [
        ForeignKey(
            entity = CategoryEntity::class,
            parentColumns = ["id"],
            childColumns = ["categoryId"],
            onDelete = ForeignKey.SET_NULL,
        ),
        ForeignKey(
            entity = TaskEntity::class,
            parentColumns = ["id"],
            childColumns = ["parentTaskId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index("categoryId"),
        Index("parentTaskId"),
        Index("deletedAt"),
        Index("startAt"),
        Index("seriesId"),
        Index("routineItemId"),
        Index(value = ["status", "dueAt"]),
    ],
)
data class TaskEntity(
    @PrimaryKey val id: String,
    val title: String,
    val createdAt: Long,
    val updatedAt: Long,
    val notes: String? = null,
    val status: TaskStatus = TaskStatus.OPEN,
    val priority: TaskPriority = TaskPriority.NONE,
    val categoryId: String? = null,
    val parentTaskId: String? = null,
    /** وقت البداية المجدول. null = غير مجدولة (مهمة بلا وقت). */
    val startAt: Long? = null,
    val plannedMinutes: Int? = null,
    /** موعد نهائي مستقل عن وقت البداية. */
    val dueAt: Long? = null,
    val actualSeconds: Long = 0L,
    val recurrenceRule: String? = null,
    val recurrenceTimeZone: String? = null,
    /** تاريخ مرجع التكرار (epochDay) يبقى ثابتًا عبر سلسلة التكرار. */
    val recurrenceAnchorEpochDay: Long? = null,
    /** معرّف سلسلة المهام المتكررة. */
    val seriesId: String? = null,
    /** مهمة وُلدت من بند في الروتين اليومي. */
    val routineItemId: String? = null,
    val completedAt: Long? = null,
    val sortOrder: Int = 0,
    val deletedAt: Long? = null,
)

@Entity(
    tableName = "habits",
    indices = [Index("deletedAt")],
)
data class HabitEntity(
    @PrimaryKey val id: String,
    val name: String,
    val notes: String? = null,
    val colorArgb: Long = 0xFF2E6B4FL,
    val frequency: HabitFrequency = HabitFrequency.DAILY,
    /** بتات أيام الأسبوع (الاثنين = 1). تُستخدم عند WEEKLY. */
    val daysOfWeek: Int = 0x7F,
    /** دقيقة اليوم للتذكير (0..1439). null = بلا تذكير. */
    val reminderMinuteOfDay: Int? = null,
    val createdAt: Long,
    val updatedAt: Long,
    val archived: Boolean = false,
    val deletedAt: Long? = null,
)

@Entity(
    tableName = "habit_logs",
    primaryKeys = ["habitId", "epochDay"],
    foreignKeys = [
        ForeignKey(
            entity = HabitEntity::class,
            parentColumns = ["id"],
            childColumns = ["habitId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("epochDay")],
)
data class HabitLogEntity(
    val habitId: String,
    val epochDay: Long,
    val completedAt: Long,
)

@Entity(
    tableName = "inbox_ideas",
    indices = [Index("deletedAt")],
)
data class InboxIdeaEntity(
    @PrimaryKey val id: String,
    val text: String,
    val notes: String? = null,
    val createdAt: Long,
    val updatedAt: Long,
    val deletedAt: Long? = null,
    val convertedTaskId: String? = null,
    val convertedAt: Long? = null,
)

@Entity(
    tableName = "routine_items",
    indices = [Index("deletedAt")],
)
data class RoutineItemEntity(
    @PrimaryKey val id: String,
    val title: String,
    /** دقيقة بداية البند من منتصف الليل (0..1439). */
    val startMinuteOfDay: Int,
    val plannedMinutes: Int,
    /** بتات الأيام التي يُطبَّق فيها البند. */
    val daysOfWeek: Int = 0x7F,
    val sortOrder: Int = 0,
    val enabled: Boolean = true,
    val createdAt: Long,
    val updatedAt: Long,
    val deletedAt: Long? = null,
)

/** طابور تغييرات محلي للمزامنة المستقبلية. يُكتب في نفس معاملة التعديل. */
@Entity(
    tableName = "sync_outbox",
    indices = [Index("syncedAt"), Index(value = ["entityType", "entityId"])],
)
data class SyncOutboxEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val entityType: String,
    val entityId: String,
    val operation: SyncOp,
    val changedAt: Long,
    val syncedAt: Long? = null,
)

@Entity(
    tableName = "focus_sessions",
    foreignKeys = [
        ForeignKey(
            entity = TaskEntity::class,
            parentColumns = ["id"],
            childColumns = ["taskId"],
            onDelete = ForeignKey.SET_NULL,
        ),
    ],
    indices = [
        Index(value = ["taskId", "startedAt"]),
        Index("startedAt"),
        Index("status"),
    ],
)
data class FocusSessionEntity(
    @PrimaryKey val id: String,
    val plannedSeconds: Long,
    val startedAt: Long,
    val rulesSnapshot: String,
    val createdAt: Long,
    val updatedAt: Long,
    val taskId: String? = null,
    val endedAt: Long? = null,
    val activeSeconds: Long = 0L,
    val pausedSeconds: Long = 0L,
    val pauseCount: Int = 0,
    val status: FocusSessionStatus = FocusSessionStatus.RUNNING,
)
