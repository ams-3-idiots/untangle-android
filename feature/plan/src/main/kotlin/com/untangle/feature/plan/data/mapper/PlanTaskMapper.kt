package com.untangle.feature.plan.data.mapper

import com.untangle.core.database.model.TaskEntity
import com.untangle.feature.plan.domain.model.PlanTask
import java.time.LocalDate
import java.time.LocalTime

private const val STATUS_DONE = "done"

internal fun List<TaskEntity>.toPlanTasks(): List<PlanTask> {
    val subtasksByParent = filter { it.parentId != null }.groupBy { it.parentId }
    return filter { it.parentId == null }.mapNotNull { parent ->
        parent.toPlanTask(subtasksByParent[parent.id].orEmpty())
    }
}

private fun TaskEntity.toPlanTask(subtasks: List<TaskEntity>): PlanTask? {
    val plannedDay = plannedFor?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: return null
    return PlanTask(
        id = id,
        title = title,
        plannedFor = plannedDay,
        startTime = plannedTime?.let { runCatching { LocalTime.parse(it) }.getOrNull() },
        estimatedMinutes = estimatedMinutes,
        subtaskMinutesSum = subtasks.sumOf { it.estimatedMinutes ?: 0 },
        isSample = isSample,
        createdAt = createdAt,
        isDone = status == STATUS_DONE,
        subtaskCount = subtasks.size,
        completedSubtaskCount = subtasks.count { it.status == STATUS_DONE },
    )
}
