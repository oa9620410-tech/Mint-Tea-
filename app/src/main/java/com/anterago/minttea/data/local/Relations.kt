package com.anterago.minttea.data.local

import androidx.room.Embedded
import androidx.room.Relation

data class TaskWithSubtasks(
    @Embedded val task: TaskEntity,
    @Relation(parentColumn = "id", entityColumn = "parentTaskId")
    val subtasks: List<TaskEntity>,
)

data class CategoryWithTasks(
    @Embedded val category: CategoryEntity,
    @Relation(parentColumn = "id", entityColumn = "categoryId")
    val tasks: List<TaskEntity>,
)

data class FocusSessionWithTask(
    @Embedded val session: FocusSessionEntity,
    @Relation(parentColumn = "taskId", entityColumn = "id")
    val task: TaskEntity?,
)

data class TaskSummary(
    @Embedded val task: TaskEntity,
    val sessionCount: Int,
    val focusSeconds: Long,
)
