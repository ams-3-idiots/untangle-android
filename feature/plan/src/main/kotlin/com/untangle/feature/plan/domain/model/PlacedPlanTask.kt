package com.untangle.feature.plan.domain.model

import java.time.Instant

internal data class PlacedPlanTask(val isReminderDropped: Boolean)

internal sealed interface ReminderMove {
    data object Shift : ReminderMove

    /** 계산도 지난 시각 검사도 없이 이 값을 그대로 쓴다. null이면 알림을 지운다. */
    data class Set(val remindAt: Instant?) : ReminderMove
}

internal sealed interface DroppedAtWrite {
    data object Stamp : DroppedAtWrite

    data object Keep : DroppedAtWrite

    /** null이면 끌어 놓은 시각을 지운다. */
    data class Set(val droppedAt: String?) : DroppedAtWrite
}
