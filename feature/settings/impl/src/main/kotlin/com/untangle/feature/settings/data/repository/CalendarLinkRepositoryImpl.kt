package com.untangle.feature.settings.data.repository

import com.untangle.core.calendar.CalendarProviderReader
import com.untangle.core.calendar.model.ProviderCalendar
import com.untangle.core.database.dao.EventDao
import com.untangle.core.database.model.CalendarLinkEntity
import com.untangle.feature.settings.domain.model.DeviceCalendar
import com.untangle.feature.settings.domain.repository.CalendarLinkRepository
import javax.inject.Inject

internal class CalendarLinkRepositoryImpl @Inject constructor(
    private val eventDao: EventDao,
    private val calendarProviderReader: CalendarProviderReader,
) : CalendarLinkRepository {

    override suspend fun linkedCalendarId(): Long? = eventDao.getLinkedCalendar()?.calendarId

    override suspend fun loadCalendars(): List<DeviceCalendar> =
        calendarProviderReader.loadCalendars().map { it.toDomain() }

    override suspend fun link(calendar: DeviceCalendar) {
        eventDao.upsertCalendarLink(
            CalendarLinkEntity(
                accountName = calendar.accountName,
                accountType = calendar.accountType,
                calendarId = calendar.id,
                calendarSyncId = calendar.syncId,
                isWritable = calendar.isWritable,
            ),
        )
    }

    override suspend fun unlink() {
        eventDao.deleteCalendarLink()
    }
}

private fun ProviderCalendar.toDomain() = DeviceCalendar(
    id = info.deviceCalendarId,
    accountName = info.accountName,
    accountType = info.accountType,
    syncId = info.calendarSyncId,
    displayName = displayName,
    color = color,
    isWritable = isWritable,
)
