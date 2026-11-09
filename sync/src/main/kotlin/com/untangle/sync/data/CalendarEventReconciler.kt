package com.untangle.sync.data

import com.untangle.core.auth.AuthState
import com.untangle.core.auth.TokenManager
import com.untangle.core.calendar.DeviceCalendarDataSource
import com.untangle.core.calendar.model.CalendarInfo
import com.untangle.core.calendar.model.CalendarInstance
import com.untangle.core.database.TransactionRunner
import com.untangle.core.database.dao.EventDao
import com.untangle.core.database.model.EventEntity
import com.untangle.core.database.model.EventSyncStateEntity
import com.untangle.core.datastore.calendar.CalendarLinkPreferencesDataSource
import com.untangle.core.datastore.calendar.LinkedCalendar
import kotlinx.coroutines.flow.first
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject

internal enum class CalendarReconcileResult { SYNCED, SKIPPED, FAILED }

internal data class SyncRange(val startMillis: Long, val endMillisExclusive: Long)

internal fun syncRange(today: LocalDate, zone: ZoneId): SyncRange = SyncRange(
    startMillis = today.minusDays(RANGE_PAST_DAYS).atStartOfDay(zone).toInstant().toEpochMilli(),
    endMillisExclusive = today.plusDays(RANGE_FUTURE_DAYS).atStartOfDay(zone).toInstant().toEpochMilli(),
)

private const val RANGE_PAST_DAYS = 30L
private const val RANGE_FUTURE_DAYS = 180L

internal class CalendarEventReconciler @Inject constructor(
    private val linkStore: CalendarLinkPreferencesDataSource,
    private val calendar: DeviceCalendarDataSource,
    private val eventDao: EventDao,
    private val tokenManager: TokenManager,
    private val transactionRunner: TransactionRunner,
) {

    /** 실패와 멈춤에서는 표를 그대로 둔다. 빈 기간으로 읽어 비교하면 멈춤에서 보여야 할 마지막 값이 지워진다. */
    suspend fun reconcile(today: LocalDate, zone: ZoneId): CalendarReconcileResult {
        val link = linkStore.linkedCalendar.first()
        var state = eventDao.getSyncState()
        if (state != null && (link == null || !state.isSameCalendar(link))) {
            eventDao.clearEventsAndSyncState()
            state = null
        }
        if (link == null) return CalendarReconcileResult.SKIPPED
        // 콜드 스타트의 첫 전면 진입은 인증 하이드레이션보다 먼저 온다.
        if (tokenManager.authState.first { it != AuthState.Loading } != AuthState.Authenticated) {
            return CalendarReconcileResult.SKIPPED
        }

        val info = link.toCalendarInfo()
        val range = syncRange(today, zone)
        val read = try {
            val found = calendar.findCalendar(info) ?: return CalendarReconcileResult.SKIPPED
            val instances = calendar.readInstances(info, range.startMillis, range.endMillisExclusive)
                ?: return CalendarReconcileResult.SKIPPED
            found to instances
        } catch (_: SecurityException) {
            return CalendarReconcileResult.SKIPPED
        }
        val (found, instances) = read

        val rows = instances.map { it.toEntity() }
        val newState = EventSyncStateEntity(
            accountName = link.accountName,
            accountType = link.accountType,
            calendarId = found.info.deviceCalendarId,
            calendarSyncId = link.calendarSyncId,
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
            return writeIfSignedIn { eventDao.applyChangedEvents(emptyList(), emptyList(), newState) }
        }

        val stored = eventDao.getKeysAndContentHashes().associate { it.key to it.contentHash }
        val upserted = rows.filter { stored[it.key] != it.contentHash }
        val removed = stored.keys - rows.mapTo(HashSet()) { it.key }
        return writeIfSignedIn { eventDao.applyChangedEvents(upserted, removed.toList(), newState) }
    }

    /** 인증 확인과 쓰기가 한 트랜잭션이라, 세션 폐기가 표를 비운 뒤에 앞 계정의 회차를 다시 쓰지 않는다. */
    private suspend fun writeIfSignedIn(write: suspend () -> Unit): CalendarReconcileResult = transactionRunner.run {
        if (tokenManager.authState.value != AuthState.Authenticated) return@run CalendarReconcileResult.SKIPPED
        write()
        CalendarReconcileResult.SYNCED
    }
}

// 로컬 캘린더는 calendarSyncId가 없어 기기 안 번호로 가른다.
private fun EventSyncStateEntity.isSameCalendar(link: LinkedCalendar): Boolean =
    accountName == link.accountName &&
        accountType == link.accountType &&
        calendarSyncId == link.calendarSyncId &&
        (calendarSyncId != null || calendarId == link.deviceCalendarId)

private fun LinkedCalendar.toCalendarInfo() = CalendarInfo(accountName, accountType, calendarSyncId, deviceCalendarId)

internal fun CalendarInstance.toEntity(): EventEntity {
    val row = EventEntity(
        eventId = eventId,
        originalStartMillis = originalStartMillis,
        beginMillis = beginMillis,
        endMillis = endMillis,
        isAllDay = isAllDay,
        timeZone = timeZone,
        originalEventId = originalEventId,
        syncId = syncId,
        title = title,
        location = location,
        description = description,
        rrule = rrule,
        contentHash = 0L,
    )
    return row.copy(contentHash = rowHash(row))
}

/**
 * 다음 실행에서도 같은 값이 나와야 해서 칸 순서·구분자·빈 값 표기를 고정한 FNV-1a 64비트다.
 * 칸을 더하면 그 칸도 넣는다. 빠진 칸은 기기 캘린더에서 바뀌어도 사본에 들어오지 않는다.
 */
internal fun rowHash(row: EventEntity): Long = fnv1a(
    listOf(
        row.eventId, row.originalStartMillis, row.beginMillis, row.endMillis, row.isAllDay, row.timeZone,
        row.originalEventId, row.syncId, row.title, row.location, row.description, row.rrule,
    ).joinToString(FIELD_SEPARATOR) { it?.toString() ?: NULL_MARK },
)

/** 행은 쿼리가 키 순서로 돌려준 순서 그대로 잇는다. */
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
