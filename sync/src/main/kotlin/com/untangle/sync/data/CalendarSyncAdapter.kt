package com.untangle.sync.data

import com.untangle.core.auth.AuthState
import com.untangle.core.auth.TokenManager
import com.untangle.core.calendar.CalendarProviderReader
import com.untangle.core.calendar.model.TimeRange
import com.untangle.core.database.dao.EventDao
import com.untangle.core.database.model.EventSyncStateEntity
import com.untangle.sync.data.mapper.toCalendarInfo
import com.untangle.sync.data.mapper.toEntity
import com.untangle.sync.util.eventListToHash
import kotlinx.coroutines.flow.first
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject

internal enum class CalendarSyncResult { SYNCED, SKIPPED, FAILED }

internal fun syncRange(today: LocalDate, zone: ZoneId): TimeRange = TimeRange(
    startMillis = today.minusDays(RANGE_PAST_DAYS).atStartOfDay(zone).toInstant().toEpochMilli(),
    endMillisExclusive = today.plusDays(RANGE_FUTURE_DAYS).atStartOfDay(zone).toInstant().toEpochMilli(),
)

private const val RANGE_PAST_DAYS = 30L
private const val RANGE_FUTURE_DAYS = 180L

internal class CalendarSyncAdapter @Inject constructor(
    private val calendar: CalendarProviderReader,
    private val eventDao: EventDao,
    private val tokenManager: TokenManager,
) {

    suspend fun sync(today: LocalDate, zone: ZoneId): CalendarSyncResult {
        val link = eventDao.getCalendarLink()
        val state = eventDao.getSyncState()
        if (link == null) {
            // 연동을 끈 것만 비운다. 캘린더가 바뀐 것은 아래 짝짓기가 옛 캘린더의 행을 지우고 새 캘린더의 행을 넣는다.
            if (state != null) eventDao.clearEventsAndSyncState()
            return CalendarSyncResult.SKIPPED
        }
        // 콜드 스타트의 첫 전면 진입은 인증 하이드레이션보다 먼저 온다.
        if (tokenManager.authState.first { it != AuthState.Loading } != AuthState.Authenticated) {
            return CalendarSyncResult.SKIPPED
        }

        val info = link.toCalendarInfo()
        val range = syncRange(today, zone)
        val read = try {
            val found = calendar.lookupCalendar(info) ?: return CalendarSyncResult.SKIPPED
            val instances = calendar.loadInstances(info, range)
                ?: return CalendarSyncResult.SKIPPED
            found to instances
        } catch (_: SecurityException) {
            return CalendarSyncResult.SKIPPED
        }
        val (found, instances) = read

        val rows = instances.map { it.toEntity(link.calendarId) }
        val stored = eventDao.getKeysAndContentHashes().associate { it.key to it.contentHash }
        val upserted = rows.filter { stored[it.key] != it.contentHash }
        val removed = stored.keys - rows.mapTo(HashSet()) { it.key }
        val newState = EventSyncStateEntity(
            rangeStartMillis = range.startMillis,
            rangeEndMillis = range.endMillisExclusive,
            rangeTimeZone = zone.id,
            calendarColor = found.color,
            fullHash = eventListToHash(rows),
        )
        eventDao.applyChangedEvents(upserted, removed.toList(), newState)
        return CalendarSyncResult.SYNCED
    }
}
