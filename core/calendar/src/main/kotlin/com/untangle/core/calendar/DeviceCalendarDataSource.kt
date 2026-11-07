package com.untangle.core.calendar

import kotlinx.coroutines.flow.Flow

interface DeviceCalendarDataSource {
    suspend fun listCalendars(): CalendarResult<List<DeviceCalendar>>

    suspend fun findCalendar(ref: CalendarRef): CalendarResult<DeviceCalendar>

    /** 끝은 포함하지 않는다. 시작이 끝보다 앞서야 한다. */
    suspend fun readInstances(
        ref: CalendarRef,
        startMillis: Long,
        endMillisExclusive: Long,
    ): CalendarResult<List<CalendarInstance>>

    /** 제공자가 어느 캘린더가 바뀌었는지 알리지 않아, 다른 캘린더의 변경에도 신호가 나간다. */
    fun observeChanges(): Flow<CalendarChange>
}

sealed interface CalendarResult<out T> {
    data class Success<T>(val value: T) : CalendarResult<T>

    data object PermissionDenied : CalendarResult<Nothing>

    /** 빈 목록과 다르다. 빈 목록은 기간 안에 일정이 없다는 뜻이다. */
    data object CalendarNotFound : CalendarResult<Nothing>
}

sealed interface CalendarChange {
    data object Changed : CalendarChange

    /** 관찰을 시작하지 못한 것이다. 이 값 뒤에 흐름이 끝나므로 권한을 받은 뒤 다시 모은다. */
    data object PermissionDenied : CalendarChange
}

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
    /** 반복 일정의 회차가 원래 시작하는 시각이다. 반복이 아니면 null이다. */
    val originalStartMillis: Long?,
    val syncId: String?,
    val title: String?,
    val location: String?,
    val description: String?,
    val rrule: String?,
)
