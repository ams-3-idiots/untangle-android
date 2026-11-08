package com.untangle.core.calendar.model

data class DeviceCalendarType(
    val info: CalendarInfo,
    val displayName: String?,
    val color: Int?,
    val isWritable: Boolean,
    val isLocal: Boolean,
    val isPrimary: Boolean,
)

/**
 * 동기화 계정은 [calendarSyncId], 로컬 캘린더는 [deviceCalendarId]로 찾는다.
 * 둘 다 없으면 찾을 수 없다. 저장했다가 넘길 값은 [DeviceCalendarType.info]에서 얻는다.
 */
data class CalendarInfo(
    val accountName: String,
    val accountType: String,
    val calendarSyncId: String?,
    val deviceCalendarId: Long?,
)
