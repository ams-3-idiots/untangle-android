package com.untangle.feature.plan.domain.model

import java.time.Instant

internal data class PlacedPlanTask(val isReminderDropped: Boolean)

internal sealed interface ReminderMove {
    data object Shift : ReminderMove

    /** 지난 시각 검사 없이 그대로 쓴다(null = 알림 삭제). */
    data class Set(val remindAt: Instant?) : ReminderMove
}

internal sealed interface EstimatedMinutesWrite {
    data object Keep : EstimatedMinutesWrite

    data class Set(val minutes: Int?) : EstimatedMinutesWrite
}

internal sealed interface DroppedAtWrite {
    data object Stamp : DroppedAtWrite

    data object Keep : DroppedAtWrite

    data class Set(val droppedAt: String?) : DroppedAtWrite
}
