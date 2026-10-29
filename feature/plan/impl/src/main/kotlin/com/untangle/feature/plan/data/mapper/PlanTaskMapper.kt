package com.untangle.feature.plan.data.mapper

import com.untangle.core.database.model.PlanDayRow
import com.untangle.core.database.model.TaskEntity
import com.untangle.feature.plan.domain.model.PlanSubtask
import com.untangle.feature.plan.domain.model.PlanTask
import com.untangle.feature.plan.domain.model.PlanTaskDetail
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime

private const val STATUS_ACTIVE = "active"
private const val STATUS_DONE = "done"
private const val NO_IMPORTANCE_RANK = 4

// 순서 정본은 TaskDao.observeInbox와 TodoInboxUiState.toUiState다. 한쪽이 바뀌면 같이 바꾼다.
private val activeOrder = compareBy<TaskEntity, Instant?>(nullsLast()) { it.remindAt.toInstantOrNull() }
    .thenBy { it.importance ?: NO_IMPORTANCE_RANK }
    .thenBy { it.sortOrder }
    .thenBy { it.id }

private val doneOrder = compareBy<TaskEntity, Instant?>(nullsLast(reverseOrder())) { it.completedAt.toInstantOrNull() }
    .thenBy { it.sortOrder }
    .thenBy { it.id }

// 하루 스트림은 행을 만든 순서로 내므로 수정 시트와 같은 저장 순서로 다시 놓는다.
private val subtaskOrder = compareBy<TaskEntity> { it.sortOrder }.thenBy { it.id }

internal fun List<PlanDayRow>.toPlanTasks(): List<PlanTask> {
    val subtasksByParent = map { it.task }.filter { it.parentId != null }.groupBy { it.parentId }
    val (done, notDone) = filter { it.task.parentId == null }.partition { it.task.status == STATUS_DONE }
    val ordered = notDone.sortedWith(compareBy<PlanDayRow, TaskEntity>(activeOrder) { it.task }) +
        done.sortedWith(compareBy<PlanDayRow, TaskEntity>(doneOrder) { it.task })
    return ordered.mapNotNull { (parent, droppedAt) ->
        parent.toPlanTask(subtasksByParent[parent.id].orEmpty(), droppedAt)
    }
}

private fun TaskEntity.toPlanTask(subtasks: List<TaskEntity>, droppedAt: String?): PlanTask? {
    val plannedDay = plannedFor?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: return null
    return PlanTask(
        id = id,
        title = title,
        plannedFor = plannedDay,
        startTime = plannedTime.toLocalTimeOrNull(),
        remindAt = remindAt.toInstantOrNull(),
        estimatedMinutes = estimatedMinutes,
        subtaskMinutesSum = subtasks.sumOf { it.estimatedMinutes ?: 0 },
        isSample = isSample,
        createdAt = createdAt,
        droppedAt = droppedAt,
        isDone = status == STATUS_DONE,
        importance = importance,
        sortOrder = sortOrder,
        subtasks = subtasks.sortedWith(subtaskOrder).map { it.toPlanSubtask() },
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
        startTime = plannedTime.toLocalTimeOrNull(),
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

internal fun String?.toLocalTimeOrNull(): LocalTime? = this?.let { runCatching { LocalTime.parse(it) }.getOrNull() }

internal fun String?.toInstantOrNull(): Instant? = this?.let { runCatching { Instant.parse(it) }.getOrNull() }
