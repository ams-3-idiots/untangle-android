package com.untangle.feature.plan.data.mapper

import com.untangle.core.database.model.TaskEntity
import com.untangle.feature.plan.domain.model.PlanTask
import com.untangle.feature.plan.domain.timeline.blockMinutes
import java.time.LocalDate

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
        // tasks에 시작 시각 칸이 아직 없어 항상 null이다. 칸이 생기면 여기서 읽는다.
        startTime = null,
        blockMinutes = blockMinutes(estimatedMinutes, subtasks.sumOf { it.estimatedMinutes ?: 0 }),
        estimatedMinutes = estimatedMinutes,
        isSample = isSample,
        createdAt = createdAt,
        isDone = status == STATUS_DONE,
        subtaskCount = subtasks.size,
        completedSubtaskCount = subtasks.count { it.status == STATUS_DONE },
    )
}
