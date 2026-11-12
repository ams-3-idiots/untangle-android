package com.untangle.sync.data.mapper

import com.untangle.core.calendar.model.CalendarInfo
import com.untangle.core.calendar.model.ProviderInstance
import com.untangle.core.database.model.CalendarLinkEntity
import com.untangle.core.database.model.EventEntity

internal fun CalendarLinkEntity.toCalendarInfo() = CalendarInfo(accountName, accountType, calendarSyncId, calendarId)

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
    return row.copy(contentHash = contentHash(row))
}

private fun contentHash(row: EventEntity): Long = fnv1a(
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
