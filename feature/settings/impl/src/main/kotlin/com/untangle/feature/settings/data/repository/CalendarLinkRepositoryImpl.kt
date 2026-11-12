package com.untangle.feature.settings.data.repository

import com.untangle.core.analytics.crash.api.CrashReporter
import com.untangle.core.calendar.CalendarProviderReader
import com.untangle.core.calendar.model.ProviderCalendar
import com.untangle.core.common.result.runCatchingCancellable
import com.untangle.core.database.dao.EventDao
import com.untangle.core.database.model.CalendarLinkEntity
import com.untangle.core.database.retryOnError
import com.untangle.feature.settings.domain.model.DeviceCalendar
import com.untangle.feature.settings.domain.model.LinkedCalendar
import com.untangle.feature.settings.domain.repository.CalendarLinkRepository
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

internal class CalendarLinkRepositoryImpl @Inject constructor(
    private val eventDao: EventDao,
    private val calendarProviderReader: CalendarProviderReader,
    private val crashReporter: CrashReporter,
) : CalendarLinkRepository {

    override fun observeLinkedCalendar(): Flow<LinkedCalendar?> =
        eventDao.observeCalendarLink()
            .retryOnError(crashReporter::recordException)
            .map { link ->
                link?.let {
                    // 이름은 표시용이라, 목록을 읽지 못해도 연동은 켜진 것으로 보인다.
                    val displayName = runCatchingCancellable { calendarProviderReader.loadCalendars() }
                        .getOrNull()
                        ?.firstOrNull { calendar -> calendar.info.deviceCalendarId == it.calendarId }
                        ?.displayName
                    LinkedCalendar(id = it.calendarId, accountName = it.accountName, displayName = displayName)
                }
            }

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
    isPrimary = isPrimary,
)
