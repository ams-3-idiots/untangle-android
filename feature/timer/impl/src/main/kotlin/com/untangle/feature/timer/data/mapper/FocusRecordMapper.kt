package com.untangle.feature.timer.data.mapper

import com.untangle.core.common.time.toUtcIsoMillis
import com.untangle.core.database.model.FocusRecordEntity
import com.untangle.feature.timer.domain.model.FocusRecord
import com.untangle.feature.timer.domain.model.TimerMode
import java.util.UUID

internal fun FocusRecord.toEntity(createdAt: String) = FocusRecordEntity(
    id = UUID.randomUUID().toString(),
    taskId = taskId,
    rootTaskId = rootTaskId,
    startedAt = startedAt.toUtcIsoMillis(),
    endedAt = endedAt.toUtcIsoMillis(),
    seconds = seconds,
    mode = mode.toCode(),
    sessionId = sessionId,
    createdAt = createdAt,
)

internal fun TimerMode.toCode(): String = when (this) {
    TimerMode.POMODORO -> "pomodoro"
    TimerMode.STOPWATCH -> "stopwatch"
    TimerMode.BREAK -> error("휴식 구간은 저장하지 않는다")
}
