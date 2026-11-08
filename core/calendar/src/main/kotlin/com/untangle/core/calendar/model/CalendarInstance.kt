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
    val syncId: String?,
    val title: String?,
    val location: String?,
    val description: String?,
    val rrule: String?,
)

enum class IdentityKeyKind { ICAL_UID, FALLBACK }
