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
 * 동기화 계정은 [calendarSyncId]로 찾는다: 계정을 지웠다 다시 추가하면 [deviceCalendarId]가 바뀐다.
 * 로컬 캘린더는 [deviceCalendarId]로 찾는다. [calendarSyncId]가 없는 동기화 계정 캘린더는 찾을 수 없다.
 * 저장했다가 넘길 값은 [DeviceCalendarType.info]에서 얻는다.
 */
data class CalendarInfo(
    val accountName: String,
    val accountType: String,
    val calendarSyncId: String?,
    /** 캘린더 표의 `_ID`. 기기 안에서만 통하고, 지웠다 만들면 재사용될 수 있다. */
    val deviceCalendarId: Long,
)
