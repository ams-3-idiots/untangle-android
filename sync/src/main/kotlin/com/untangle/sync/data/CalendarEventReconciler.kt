package com.untangle.sync.data

import com.untangle.core.auth.AuthState
import com.untangle.core.auth.TokenManager
import com.untangle.core.calendar.CalendarProviderReader
import com.untangle.core.calendar.model.CalendarInfo
import com.untangle.core.calendar.model.ProviderInstance
import com.untangle.core.calendar.model.TimeRange
import com.untangle.core.database.TransactionRunner
import com.untangle.core.database.dao.EventDao
import com.untangle.core.database.model.CalendarLinkEntity
import com.untangle.core.database.model.EventEntity
import com.untangle.core.database.model.EventSyncStateEntity
import kotlinx.coroutines.flow.first
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject

internal enum class CalendarReconcileResult { SYNCED, SKIPPED, FAILED }

internal fun syncRange(today: LocalDate, zone: ZoneId): TimeRange = TimeRange(
    startMillis = today.minusDays(RANGE_PAST_DAYS).atStartOfDay(zone).toInstant().toEpochMilli(),
    endMillisExclusive = today.plusDays(RANGE_FUTURE_DAYS).atStartOfDay(zone).toInstant().toEpochMilli(),
)

private const val RANGE_PAST_DAYS = 30L
private const val RANGE_FUTURE_DAYS = 180L

internal class CalendarEventReconciler @Inject constructor(
    private val calendar: CalendarProviderReader,
    private val eventDao: EventDao,
    private val tokenManager: TokenManager,
    private val transactionRunner: TransactionRunner,
) {

    suspend fun reconcile(today: LocalDate, zone: ZoneId): CalendarReconcileResult {
        val link = eventDao.getLinkedCalendar()
        val state = eventDao.getSyncState()
        if (link == null) {
            // 연동을 끈 것만 비운다. 캘린더가 바뀐 것은 아래 짝짓기가 옛 캘린더의 행을 지우고 새 캘린더의 행을 넣는다.
            if (state != null) eventDao.clearEventsAndSyncState()
            return CalendarReconcileResult.SKIPPED
        }
        // 콜드 스타트의 첫 전면 진입은 인증 하이드레이션보다 먼저 온다.
        if (tokenManager.authState.first { it != AuthState.Loading } != AuthState.Authenticated) {
            return CalendarReconcileResult.SKIPPED
        }

        val info = link.toCalendarInfo()
        val range = syncRange(today, zone)
        val read = try {
            val found = calendar.lookupCalendar(info) ?: return CalendarReconcileResult.SKIPPED
            val instances = calendar.loadInstances(info, range)
                ?: return CalendarReconcileResult.SKIPPED
            found to instances
        } catch (_: SecurityException) {
            return CalendarReconcileResult.SKIPPED
        }
        val (found, instances) = read

        val rows = instances.map { it.toEntity(link.calendarId) }
        val newState = EventSyncStateEntity(
            rangeStartMillis = range.startMillis,
            rangeEndMillis = range.endMillisExclusive,
            rangeTimeZone = zone.id,
            calendarColor = found.color,
            fullHash = fullHash(rows),
        )

        if (state != null && state.hasSameRange(range.startMillis, range.endMillisExclusive) &&
            state.fullHash == newState.fullHash
        ) {
            if (state == newState) return CalendarReconcileResult.SYNCED
            return writeIfStillLinked(link) { eventDao.applyChangedEvents(emptyList(), emptyList(), newState) }
        }

        val stored = eventDao.getKeysAndContentHashes().associate { it.key to it.contentHash }
        val upserted = rows.filter { stored[it.key] != it.contentHash }
        val removed = stored.keys - rows.mapTo(HashSet()) { it.key }
        return writeIfStillLinked(link) { eventDao.applyChangedEvents(upserted, removed.toList(), newState) }
    }

    /** 인증과 연결 확인이 쓰기와 한 트랜잭션이라, 회차를 읽는 동안 세션 폐기나 연결 바뀜이 있었으면 읽은 회차를 쓰지 않는다. */
    private suspend fun writeIfStillLinked(link: CalendarLinkEntity, write: suspend () -> Unit): CalendarReconcileResult = transactionRunner.run {
        if (tokenManager.authState.value != AuthState.Authenticated) return@run CalendarReconcileResult.SKIPPED
        if (eventDao.getLinkedCalendar() != link) return@run CalendarReconcileResult.SKIPPED
        write()
        CalendarReconcileResult.SYNCED
    }
}

private fun CalendarLinkEntity.toCalendarInfo() = CalendarInfo(accountName, accountType, calendarSyncId, calendarId)

internal fun ProviderInstance.toEntity(calendarId: Long): EventEntity {
    val row = EventEntity(
        eventId = eventId,
        calendarId = calendarId,
        originalStartMillis = originalStartMillis,
        beginMillis = beginMillis,
        endMillis = endMillis,
        isAllDay = isAllDay,
        timeZone = timeZone,
        originalEventId = originalEventId,
        iCalUid = iCalUid,
        syncId = syncId,
        originalSyncId = originalSyncId,
        title = title,
        location = location,
        description = description,
        rrule = rrule,
        contentHash = 0L,
    )
    return row.copy(contentHash = rowHash(row))
}

internal fun rowHash(row: EventEntity): Long = fnv1a(
    listOf(
        row.eventId, row.calendarId, row.originalStartMillis, row.beginMillis, row.endMillis, row.isAllDay, row.timeZone,
        row.originalEventId, row.iCalUid, row.syncId, row.originalSyncId, row.title, row.location, row.description, row.rrule,
    // 길이를 앞에 붙여, 값에 구분자가 들어 있어도 칸 경계가 다른 두 행이 같은 문자열이 되지 않는다.
    ).joinToString(FIELD_SEPARATOR) { it?.toString()?.let { s -> "${s.length}:$s" } ?: NULL_MARK },
)

internal fun fullHash(rows: List<EventEntity>): Long =
    fnv1a(rows.joinToString(FIELD_SEPARATOR) { it.contentHash.toString() })

private fun fnv1a(text: String): Long {
    var hash = FNV_OFFSET
    for (byte in text.encodeToByteArray()) {
        hash = (hash xor (byte.toLong() and 0xFF)) * FNV_PRIME
    }
    return hash
}

private const val FIELD_SEPARATOR = "\u001F"
private const val NULL_MARK = "\u0000"
private const val FNV_OFFSET = -0x340d631b7bdddcdbL
private const val FNV_PRIME = 0x100000001b3L
