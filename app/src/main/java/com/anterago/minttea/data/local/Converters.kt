package com.anterago.minttea.data.local

import androidx.room.TypeConverter

class Converters {
    @TypeConverter fun taskStatusToString(value: TaskStatus): String = value.name
    @TypeConverter fun stringToTaskStatus(value: String): TaskStatus = TaskStatus.valueOf(value)

    @TypeConverter fun taskPriorityToString(value: TaskPriority): String = value.name
    @TypeConverter fun stringToTaskPriority(value: String): TaskPriority = TaskPriority.valueOf(value)

    @TypeConverter fun sessionStatusToString(value: FocusSessionStatus): String = value.name
    @TypeConverter fun stringToSessionStatus(value: String): FocusSessionStatus = FocusSessionStatus.valueOf(value)

    @TypeConverter fun habitFrequencyToString(value: HabitFrequency): String = value.name
    @TypeConverter fun stringToHabitFrequency(value: String): HabitFrequency = HabitFrequency.valueOf(value)

    @TypeConverter fun syncOpToString(value: SyncOp): String = value.name
    @TypeConverter fun stringToSyncOp(value: String): SyncOp = SyncOp.valueOf(value)
}
