package com.untangle.feature.settings.data.repository

import com.untangle.core.calendar.CalendarProviderReader
import com.untangle.core.calendar.model.CalendarInfo
import com.untangle.core.calendar.model.ProviderCalendar
import com.untangle.core.common.result.runCatchingCancellable
import com.untangle.core.database.dao.EventDao
import com.untangle.core.database.model.CalendarLinkEntity
import com.untangle.feature.settings.domain.model.DeviceCalendar
import com.untangle.feature.settings.domain.model.UnlinkScope
import com.untangle.feature.settings.domain.repository.CalendarLinkRepository
import javax.inject.Inject

internal class CalendarLinkRepositoryImpl @Inject constructor(
    private val eventDao: EventDao,
    private val calendarProviderReader: CalendarProviderReader,
) : CalendarLinkRepository {

    // 동기화 계정의 캘린더는 계정을 다시 추가하면 기기 안 번호가 바뀌므로 :sync와 같은 규칙으로 다시 찾는다.
    // 권한이 없거나 찾지 못하면 저장한 번호를 쓴다.
    override suspend fun linkedCalendarId(): Long? {
        val link = eventDao.getLinkedCalendar() ?: return null
        val info = CalendarInfo(link.accountName, link.accountType, link.calendarSyncId, link.calendarId)
        return runCatchingCancellable { calendarProviderReader.lookupCalendar(info) }.getOrNull()
            ?.info?.deviceCalendarId ?: link.calendarId
    }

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

    override suspend fun unlink(scope: UnlinkScope) {
        eventDao.unlinkCalendar(
            keepStartedBeforeMillis = when (scope) {
                UnlinkScope.FROM_NOW -> System.currentTimeMillis()
                UnlinkScope.ALL -> null
            },
        )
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
