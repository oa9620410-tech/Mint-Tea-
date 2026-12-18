package com.anterago.minttea.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface CategoryDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(category: CategoryEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIgnore(categories: List<CategoryEntity>)

    @Update
    suspend fun update(category: CategoryEntity)

    @Query("SELECT * FROM categories WHERE deletedAt IS NULL ORDER BY name")
    fun observeActive(): Flow<List<CategoryEntity>>

    @Query("SELECT * FROM categories WHERE deletedAt IS NULL ORDER BY name")
    suspend fun getActiveOnce(): List<CategoryEntity>

    @Query("SELECT COUNT(*) FROM categories WHERE deletedAt IS NULL")
    suspend fun countActive(): Int

    @Transaction
    @Query("SELECT * FROM categories WHERE id = :id")
    fun observeWithTasks(id: String): Flow<CategoryWithTasks?>

    @Query("UPDATE categories SET deletedAt = :now, updatedAt = :now WHERE id = :id")
    suspend fun softDelete(id: String, now: Long)
}

@Dao
interface TaskDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(task: TaskEntity)

    @Update
    suspend fun update(task: TaskEntity)

    @Query(
        "SELECT * FROM tasks WHERE deletedAt IS NULL AND parentTaskId IS NULL " +
            "ORDER BY (startAt IS NULL) ASC, startAt ASC, createdAt DESC"
    )
    fun observeActive(): Flow<List<TaskEntity>>

    @Query("SELECT * FROM tasks WHERE deletedAt IS NULL")
    fun observeAllFlat(): Flow<List<TaskEntity>>

    @Query("SELECT * FROM tasks WHERE deletedAt IS NULL")
    suspend fun getAllActiveOnce(): List<TaskEntity>

    @Query("SELECT * FROM tasks WHERE id = :id AND deletedAt IS NULL")
    suspend fun getById(id: String): TaskEntity?

    /** يشمل المحذوفة ناعمًا (للمزامنة والفحص). */
    @Query("SELECT * FROM tasks WHERE id = :id")
    suspend fun getAnyById(id: String): TaskEntity?

    @Query("SELECT * FROM tasks WHERE id = :id")
    fun observeById(id: String): Flow<TaskEntity?>

    @Query("SELECT * FROM tasks WHERE parentTaskId = :parentId AND deletedAt IS NULL ORDER BY sortOrder, createdAt")
    fun observeSubtasks(parentId: String): Flow<List<TaskEntity>>

    @Transaction
    @Query("SELECT * FROM tasks WHERE id = :id")
    fun observeWithSubtasks(id: String): Flow<TaskWithSubtasks?>

    @Query(
        "SELECT tasks.*, COUNT(focus_sessions.id) AS sessionCount, " +
            "COALESCE(SUM(focus_sessions.activeSeconds), 0) AS focusSeconds " +
            "FROM tasks LEFT JOIN focus_sessions ON focus_sessions.taskId = tasks.id " +
            "WHERE tasks.id = :id AND tasks.deletedAt IS NULL " +
            "GROUP BY tasks.id"
    )
    fun observeSummary(id: String): Flow<TaskSummary?>

    @Query(
        "SELECT * FROM tasks WHERE deletedAt IS NULL AND routineItemId = :routineItemId " +
            "AND startAt >= :dayStart AND startAt < :dayEnd LIMIT 1"
    )
    suspend fun findRoutineTask(routineItemId: String, dayStart: Long, dayEnd: Long): TaskEntity?

    @Query("UPDATE tasks SET deletedAt = :now, updatedAt = :now WHERE id = :id")
    suspend fun softDelete(id: String, now: Long)
}

@Dao
interface HabitDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(habit: HabitEntity)

    @Update
    suspend fun update(habit: HabitEntity)

    @Query("SELECT * FROM habits WHERE deletedAt IS NULL ORDER BY createdAt")
    fun observeActive(): Flow<List<HabitEntity>>

    @Query("SELECT * FROM habits WHERE deletedAt IS NULL ORDER BY createdAt")
    suspend fun getActiveOnce(): List<HabitEntity>

    @Query("SELECT * FROM habits WHERE id = :id AND deletedAt IS NULL")
    suspend fun getById(id: String): HabitEntity?

    @Query("UPDATE habits SET deletedAt = :now, updatedAt = :now WHERE id = :id")
    suspend fun softDelete(id: String, now: Long)
}

@Dao
interface HabitLogDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(log: HabitLogEntity)

    @Query("DELETE FROM habit_logs WHERE habitId = :habitId AND epochDay = :epochDay")
    suspend fun delete(habitId: String, epochDay: Long)

    @Query("SELECT * FROM habit_logs ORDER BY epochDay DESC")
    fun observeAll(): Flow<List<HabitLogEntity>>

    @Query("SELECT * FROM habit_logs WHERE habitId = :habitId ORDER BY epochDay DESC")
    fun observeForHabit(habitId: String): Flow<List<HabitLogEntity>>

    @Query("SELECT * FROM habit_logs WHERE habitId = :habitId AND epochDay = :epochDay LIMIT 1")
    suspend fun get(habitId: String, epochDay: Long): HabitLogEntity?
}

@Dao
interface InboxDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(idea: InboxIdeaEntity)

    @Update
    suspend fun update(idea: InboxIdeaEntity)

    @Query("SELECT * FROM inbox_ideas WHERE deletedAt IS NULL ORDER BY createdAt DESC")
    fun observeActive(): Flow<List<InboxIdeaEntity>>

    @Query("SELECT * FROM inbox_ideas WHERE id = :id AND deletedAt IS NULL")
    suspend fun getById(id: String): InboxIdeaEntity?

    @Query("UPDATE inbox_ideas SET deletedAt = :now, updatedAt = :now WHERE id = :id")
    suspend fun softDelete(id: String, now: Long)
}

@Dao
interface RoutineDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(item: RoutineItemEntity)

    @Update
    suspend fun update(item: RoutineItemEntity)

    @Query("SELECT * FROM routine_items WHERE deletedAt IS NULL ORDER BY startMinuteOfDay, sortOrder")
    fun observeActive(): Flow<List<RoutineItemEntity>>

    @Query("SELECT * FROM routine_items WHERE deletedAt IS NULL ORDER BY startMinuteOfDay, sortOrder")
    suspend fun getActiveOnce(): List<RoutineItemEntity>

    @Query("SELECT * FROM routine_items WHERE id = :id AND deletedAt IS NULL")
    suspend fun getById(id: String): RoutineItemEntity?

    @Query("UPDATE routine_items SET deletedAt = :now, updatedAt = :now WHERE id = :id")
    suspend fun softDelete(id: String, now: Long)
}

@Dao
interface SyncDao {
    @Insert
    suspend fun insert(entry: SyncOutboxEntity)

    @Query("SELECT * FROM sync_outbox WHERE syncedAt IS NULL ORDER BY changedAt ASC, id ASC")
    fun observePending(): Flow<List<SyncOutboxEntity>>

    @Query("SELECT * FROM sync_outbox WHERE syncedAt IS NULL ORDER BY changedAt ASC, id ASC")
    suspend fun getPendingOnce(): List<SyncOutboxEntity>

    @Query("SELECT COUNT(*) FROM sync_outbox WHERE syncedAt IS NULL")
    fun observePendingCount(): Flow<Int>

    @Query("UPDATE sync_outbox SET syncedAt = :at WHERE id IN (:ids)")
    suspend fun markSynced(ids: List<Long>, at: Long)

    @Query("DELETE FROM sync_outbox WHERE syncedAt IS NOT NULL AND syncedAt < :before")
    suspend fun purgeSyncedBefore(before: Long)
}

@Dao
interface FocusSessionDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(session: FocusSessionEntity)

    @Update
    suspend fun update(session: FocusSessionEntity)

    @Query("SELECT * FROM focus_sessions WHERE status = :status LIMIT 1")
    fun observeByStatus(status: FocusSessionStatus): Flow<FocusSessionEntity?>

    @Transaction
    @Query("SELECT * FROM focus_sessions WHERE id = :id")
    fun observeWithTask(id: String): Flow<FocusSessionWithTask?>

    @Query("SELECT * FROM focus_sessions WHERE taskId = :taskId ORDER BY startedAt DESC")
    fun observeForTask(taskId: String): Flow<List<FocusSessionEntity>>
}
