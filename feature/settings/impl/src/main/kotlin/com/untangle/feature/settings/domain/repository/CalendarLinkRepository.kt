package com.untangle.feature.settings.domain.repository

import com.untangle.feature.settings.domain.model.DeviceCalendar
import com.untangle.feature.settings.domain.model.LinkedCalendar
import kotlinx.coroutines.flow.Flow

internal interface CalendarLinkRepository {
    /** 연동이 꺼져 있으면 null이다. */
    fun observeLinkedCalendar(): Flow<LinkedCalendar?>

    /** 연동이 꺼져 있으면 null이다. */
    suspend fun linkedCalendarId(): Long?

    /** 캘린더 권한이 없으면 `SecurityException`을 던진다. */
    suspend fun loadCalendars(): List<DeviceCalendar>

    suspend fun link(calendar: DeviceCalendar)

    suspend fun unlink()
}
