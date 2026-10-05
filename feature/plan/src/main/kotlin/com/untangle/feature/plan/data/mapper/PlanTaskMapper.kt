package com.untangle.feature.plan.data.mapper

import com.untangle.core.database.model.TaskEntity
import com.untangle.feature.plan.domain.model.PlanSubtask
import com.untangle.feature.plan.domain.model.PlanTask
import com.untangle.feature.plan.domain.model.PlanTaskDetail
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime

private const val STATUS_ACTIVE = "active"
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

internal fun TaskEntity.toPlanTaskDetail(subtasks: List<TaskEntity>): PlanTaskDetail? {
    if (parentId != null || (status != STATUS_ACTIVE && status != STATUS_DONE)) return null
    val plannedDay = plannedFor?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: return null
    return PlanTaskDetail(
        id = id,
        title = title,
        memo = memo,
        estimatedMinutes = estimatedMinutes,
        isDone = status == STATUS_DONE,
        remindAt = remindAt.toInstantOrNull(),
        plannedFor = plannedDay,
        focusedSeconds = focusedSeconds,
        isSample = isSample,
        subtasks = subtasks.map { it.toPlanSubtask() },
    )
}

private fun TaskEntity.toPlanSubtask(): PlanSubtask = PlanSubtask(
    id = id,
    title = title,
    isDone = status == STATUS_DONE,
    estimatedMinutes = estimatedMinutes,
    focusedSeconds = focusedSeconds,
    completedAt = completedAt.toInstantOrNull(),
)

private fun String?.toInstantOrNull(): Instant? =
    this?.let { stamp -> runCatching { Instant.parse(stamp) }.getOrNull() }
