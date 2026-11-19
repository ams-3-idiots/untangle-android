package com.untangle.feature.plan.domain.model

import java.time.LocalDateTime

/**
 * [start]·[end]는 벽시계 값이다: 시각이 있는 일정은 기기 시간대, 종일 일정은 UTC 날짜의 0시다. [end]는 포함하지 않는다.
 */
internal data class PlanCalendarEvent(
    val eventId: Long,
    val originalStartMillis: Long,
    val originalEventId: Long?,
    val beginMillis: Long,
    val endMillis: Long,
    val start: LocalDateTime,
    val end: LocalDateTime,
    val isAllDay: Boolean,
    val title: String?,
    val location: String?,
    val description: String?,
    val color: Int?,
    // 연결한 캘린더를 고를 때 판정한 값이다. 거짓이면 끌지 않는다.
    val isWritable: Boolean,
    val isRecurring: Boolean,
    /** 연동을 끌 때 남긴 지난 회차다. 그리기만 하고 누를 수 없다. */
    val isRetained: Boolean = false,
) {
    val key: String get() = "event:$eventId:$originalStartMillis"

    val occurrenceKey: String get() = "event:${originalEventId ?: eventId}:$originalStartMillis"

    val ref: PlanCalendarEventRef get() = PlanCalendarEventRef(eventId, originalStartMillis, originalEventId)
}

/** 기기 캘린더에서 쓸 회차 하나다. 예외 회차면 [originalEventId]가 그 원래 반복 일정의 번호다. */
internal data class PlanCalendarEventRef(
    val eventId: Long,
    val originalStartMillis: Long,
    val originalEventId: Long?,
)

/** 기기 캘린더에 쓰지 못한 이유다. 권한이 없으면 이 예외가 아니라 SecurityException이다. */
internal class PlanCalendarWriteException(val reason: Reason, cause: Throwable? = null) : IllegalStateException(reason.name, cause) {
    enum class Reason { CALENDAR_MISSING, EVENT_MISSING, SYNC_OFF }
}
