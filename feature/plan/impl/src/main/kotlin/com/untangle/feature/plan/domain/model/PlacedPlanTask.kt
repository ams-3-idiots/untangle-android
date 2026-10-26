package com.untangle.feature.plan.domain.model

import java.time.Instant
import java.time.LocalTime

/** `*Before`는 쓰기 직전 같은 트랜잭션에서 읽은 값이다. 날짜는 놓기가 바꾸지 않아 담지 않는다. */
internal data class PlacedPlanTask(
    val isReminderDropped: Boolean,
    val startTimeBefore: LocalTime? = null,
    val estimatedMinutesBefore: Int? = null,
    val remindAtBefore: Instant? = null,
    val droppedAtBefore: String? = null,
)

internal sealed interface ReminderMove {
    data object Shift : ReminderMove

    data class Restore(val remindAt: Instant?) : ReminderMove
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
