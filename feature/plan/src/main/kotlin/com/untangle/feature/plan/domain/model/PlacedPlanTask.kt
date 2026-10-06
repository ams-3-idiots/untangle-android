package com.untangle.feature.plan.domain.model

import java.time.Instant
import java.time.LocalTime

/** `*Before`는 쓰기 직전 같은 트랜잭션에서 읽은 값이다. 실행 취소가 이 값으로 되돌린다. */
internal data class PlacedPlanTask(
    val isReminderDropped: Boolean,
    val startTimeBefore: LocalTime? = null,
    val estimatedMinutesBefore: Int? = null,
    val remindAtBefore: Instant? = null,
    val droppedAtBefore: String? = null,
)

internal sealed interface ReminderMove {
    data object Shift : ReminderMove

    /** 지난 시각이면 null로 쓴다. 행의 값과 같으면 지났어도 그대로 둔다(null = 알림 삭제). */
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
