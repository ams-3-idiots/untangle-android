package com.untangle.feature.timer.data.mapper

import com.untangle.core.common.result.runCatchingCancellable
import com.untangle.core.database.model.TaskEntity
import com.untangle.feature.timer.domain.model.Subtask
import com.untangle.feature.timer.domain.model.Task
import java.time.Instant

internal fun TaskEntity.toTask(subtasks: List<TaskEntity>) = Task(
    id = id,
    title = title,
    estimatedMinutes = estimatedMinutes,
    isSample = isSample,
    subtasks = subtasks.map {
        Subtask(
            id = it.id,
            title = it.title,
            isDone = it.status == "done",
            focusedSeconds = it.focusedSeconds,
            completedAt = it.completedAt?.toInstantOrNull(),
        )
    },
)

private fun String.toInstantOrNull(): Instant? = runCatchingCancellable { Instant.parse(this) }.getOrNull()
