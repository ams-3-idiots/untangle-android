package com.untangle.feature.settings.domain.repository

import com.untangle.feature.settings.domain.model.DeviceCalendar
import com.untangle.feature.settings.domain.model.LinkedCalendar
import kotlinx.coroutines.flow.Flow

internal interface CalendarLinkRepository {
    fun observeLinkedCalendar(): Flow<LinkedCalendar?>

    suspend fun linkedCalendarId(): Long?

    suspend fun loadCalendars(): List<DeviceCalendar>

    suspend fun link(calendar: DeviceCalendar)

    suspend fun unlink()
}
