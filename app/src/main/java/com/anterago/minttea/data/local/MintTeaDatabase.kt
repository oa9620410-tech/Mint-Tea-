package com.anterago.minttea.data.local

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverters

@Database(
    entities = [
        CategoryEntity::class,
        TaskEntity::class,
        HabitEntity::class,
        HabitLogEntity::class,
        InboxIdeaEntity::class,
        RoutineItemEntity::class,
        SyncOutboxEntity::class,
        FocusSessionEntity::class,
    ],
    version = 2,
    exportSchema = true,
)
@TypeConverters(Converters::class)
abstract class MintTeaDatabase : RoomDatabase() {
    abstract fun categoryDao(): CategoryDao
    abstract fun taskDao(): TaskDao
    abstract fun habitDao(): HabitDao
    abstract fun habitLogDao(): HabitLogDao
    abstract fun inboxDao(): InboxDao
    abstract fun routineDao(): RoutineDao
    abstract fun syncDao(): SyncDao
    abstract fun focusSessionDao(): FocusSessionDao
}
