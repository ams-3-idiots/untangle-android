package com.untangle.core.calendar.model

data class CalendarInstance(
    val eventId: Long,
    val beginMillis: Long,
    val endMillis: Long,
    val isAllDay: Boolean,
    val timeZone: String?,
    val identityKey: String,
    val identityKeyKind: IdentityKeyKind,
    val originalStartMillis: Long?,
    /** 예외 회차가 속한 원래 반복 일정의 기기 안 번호. 예외 회차가 아니면 null이다. */
    val originalEventId: Long?,
    val syncId: String?,
    val title: String?,
    val location: String?,
    val description: String?,
    val rrule: String?,
)

enum class IdentityKeyKind { ICAL_UID, FALLBACK }
