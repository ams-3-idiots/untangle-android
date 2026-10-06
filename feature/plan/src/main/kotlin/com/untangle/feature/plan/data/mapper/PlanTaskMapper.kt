package com.untangle.feature.plan.data.mapper

import com.untangle.core.database.model.TaskEntity
import com.untangle.feature.plan.domain.model.PlanTask
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime

private const val STATUS_DONE = "done"
private const val NO_IMPORTANCE_RANK = 4

// 순서 정본은 TaskDao.observeHome과 TodoHomeUiState.toUiState다. 한쪽이 바뀌면 같이 바꾼다.
private val activeOrder = compareBy<TaskEntity, Instant?>(nullsLast()) { it.remindAt.toInstantOrNull() }
    .thenBy { it.importance ?: NO_IMPORTANCE_RANK }
    .thenBy { it.sortOrder }
    .thenBy { it.id }

private val doneOrder = compareBy<TaskEntity, Instant?>(nullsLast(reverseOrder())) { it.completedAt.toInstantOrNull() }
    .thenBy { it.sortOrder }
    .thenBy { it.id }

internal fun List<TaskEntity>.toPlanTasks(): List<PlanTask> {
    val subtasksByParent = filter { it.parentId != null }.groupBy { it.parentId }
    val (done, notDone) = filter { it.parentId == null }.partition { it.status == STATUS_DONE }
    return (notDone.sortedWith(activeOrder) + done.sortedWith(doneOrder)).mapNotNull { parent ->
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

private fun String?.toInstantOrNull(): Instant? = this?.let { runCatching { Instant.parse(it) }.getOrNull() }
