package com.untangle.sync.data

import com.untangle.core.auth.AuthState
import com.untangle.core.auth.TokenManager
import com.untangle.core.calendar.CalendarProviderReader
import com.untangle.core.calendar.model.ProviderCalendar
import com.untangle.core.calendar.model.ProviderInstance
import com.untangle.core.calendar.model.TimeRange
import com.untangle.core.database.dao.EventDao
import com.untangle.core.database.model.CalendarLinkEntity
import com.untangle.core.database.model.EventEntity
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
        val link = linkedCalendarOrClear() ?: return CalendarSyncResult.SKIPPED
        if (!isAuthenticated()) return CalendarSyncResult.SKIPPED

        val range = syncRange(today, zone)
        val (found, instances) = readDeviceCalendar(link, range) ?: return CalendarSyncResult.SKIPPED
        val currentLink = if (found.info.deviceCalendarId == link.calendarId) {
            link
        } else {
            link.copy(calendarId = found.info.deviceCalendarId, isWritable = found.isWritable)
        }
        val rows = instances.map { it.toEntity(currentLink.calendarId) }
        val newState = EventSyncStateEntity(
            rangeStartMillis = range.startMillis,
            rangeEndMillis = range.endMillisExclusive,
            rangeTimeZone = zone.id,
            calendarColor = found.color,
            fullHash = eventListToHash(rows),
        )

        val state = eventDao.getSyncState()
        val applied = when {
            state == newState && currentLink == link -> true
            hasSameEvents(state, newState) && currentLink == link ->
                eventDao.applyChangedEventsIfLinked(link, state, emptyList(), emptyList(), newState, currentLink)
            else -> writeChangedEvents(link, state, currentLink, rows, newState)
        }
        return if (applied) CalendarSyncResult.SYNCED else CalendarSyncResult.SKIPPED
    }

    // 연동을 끈 것만 비운다. 캘린더가 바뀐 것은 짝짓기가 옛 캘린더의 행을 지우고 새 캘린더의 행을 넣는다.
    private suspend fun linkedCalendarOrClear(): CalendarLinkEntity? {
        val link = eventDao.getLinkedCalendar()
        if (link == null && eventDao.getSyncState() != null) eventDao.clearEventsAndSyncStateIfUnlinked()
        return link
    }

    // 콜드 스타트의 첫 전면 진입은 인증 하이드레이션보다 먼저 온다.
    private suspend fun isAuthenticated(): Boolean =
        tokenManager.authState.first { it != AuthState.Loading } == AuthState.Authenticated

    private suspend fun readDeviceCalendar(link: CalendarLinkEntity, range: TimeRange): Pair<ProviderCalendar, List<ProviderInstance>>? {
        val info = link.toCalendarInfo()
        return try {
            val found = calendar.lookupCalendar(info) ?: return null
            found to calendar.loadResolvedInstances(found, range)
        } catch (_: SecurityException) {
            null
        }
    }

    private fun hasSameEvents(state: EventSyncStateEntity?, newState: EventSyncStateEntity): Boolean =
        state != null &&
            state.rangeStartMillis == newState.rangeStartMillis &&
            state.rangeEndMillis == newState.rangeEndMillis &&
            state.fullHash == newState.fullHash

    private suspend fun writeChangedEvents(
        link: CalendarLinkEntity,
        expectedState: EventSyncStateEntity?,
        currentLink: CalendarLinkEntity,
        rows: List<EventEntity>,
        newState: EventSyncStateEntity,
    ): Boolean {
        val stored = eventDao.getKeysAndContentHashes().associate { it.key to it.contentHash }
        val upserted = rows.filter { stored[it.key] != it.contentHash }
        val removed = stored.keys - rows.mapTo(HashSet()) { it.key }
        return eventDao.applyChangedEventsIfLinked(link, expectedState, upserted, removed.toList(), newState, currentLink)
    }
}
