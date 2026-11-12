package com.untangle.feature.settings.domain.repository

import com.untangle.feature.settings.domain.model.DeviceCalendar

internal interface CalendarLinkRepository {
    suspend fun linkedCalendarId(): Long?

    suspend fun loadCalendars(): List<DeviceCalendar>

    suspend fun link(calendar: DeviceCalendar)

    suspend fun unlink()
}
