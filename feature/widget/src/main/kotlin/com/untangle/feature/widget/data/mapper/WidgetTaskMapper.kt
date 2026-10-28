package com.untangle.feature.widget.data.mapper

import com.untangle.core.database.model.TaskEntity
import com.untangle.feature.widget.domain.model.WidgetCompletion
import com.untangle.feature.widget.domain.model.WidgetTask
import java.time.LocalTime

internal fun TaskEntity.toCompletion() = WidgetCompletion(sizeAtCreation = estimatedMinutes, isSample = isSample)

internal fun List<TaskEntity>.toWidgetTasks() = map { it.toWidgetTask() }

/** 날짜 없는 행에 남은 시각은 깨진 값이라 그리지 않는다 — 시작 시각은 배정일 위의 시각이다. */
internal fun List<TaskEntity>.toInboxTasks() = map { it.toWidgetTask().copy(startTime = null) }

private fun TaskEntity.toWidgetTask() =
    WidgetTask(
        id = id,
        title = title,
        startTime = plannedTime?.toLocalTimeOrNull(),
        isSample = isSample,
        estimatedMinutes = estimatedMinutes,
    )

/** 한 행의 깨진 값이 목록 전체를 못 그리게 두지 않는다. */
private fun String.toLocalTimeOrNull(): LocalTime? = runCatching { LocalTime.parse(this) }.getOrNull()
