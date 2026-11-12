package com.untangle.feature.plan.domain.model

import java.time.LocalDateTime

/**
 * [start]·[end]는 벽시계 값이다: 시각이 있는 일정은 기기 시간대, 종일 일정은 UTC 날짜의 0시다. [end]는 포함하지 않는다.
 */
internal data class PlanCalendarEvent(
    val eventId: Long,
    val originalStartMillis: Long,
    val beginMillis: Long,
    val endMillis: Long,
    val start: LocalDateTime,
    val end: LocalDateTime,
    val isAllDay: Boolean,
    val title: String?,
    val location: String?,
    val description: String?,
    val color: Int?,
    val isRecurring: Boolean,
) {
    val key: String get() = "event:$eventId:$originalStartMillis"
}
