package com.untangle.core.calendar.model

/**
 * 동기화 계정은 [calendarSyncId], 로컬 캘린더는 [deviceCalendarId]로 찾는다.
 * 둘 다 없으면 찾을 수 없다. 저장했다가 넘길 값은 [DeviceCalendar.ref]에서 얻는다.
 */
data class CalendarRef(
    val accountName: String,
    val accountType: String,
    val calendarSyncId: String?,
    val deviceCalendarId: Long?,
)

data class DeviceCalendar(
    val ref: CalendarRef,
    val displayName: String?,
    val color: Int?,
    val isWritable: Boolean,
    val isLocal: Boolean,
    val isPrimary: Boolean,
)

enum class IdentityKeyKind { ICAL_UID, FALLBACK }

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
