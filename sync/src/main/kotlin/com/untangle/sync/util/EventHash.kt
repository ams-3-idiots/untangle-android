package com.untangle.sync.util

import com.untangle.core.database.model.EventEntity

internal fun eventToHash(event: EventEntity): Long = fnv1a(
    listOf(
        event.eventId, event.calendarId, event.originalStartMillis, event.beginMillis, event.endMillis, event.isAllDay, event.timeZone,
        event.originalEventId, event.iCalUid, event.syncId, event.originalSyncId, event.title, event.location, event.description, event.rrule,
    ).joinToString(FIELD_SEPARATOR) { it?.toString()?.let { s -> "${s.length}:$s" } ?: NULL_MARK },
)

internal fun eventListToHash(events: List<EventEntity>): Long =
    fnv1a(events.joinToString(FIELD_SEPARATOR) { it.contentHash.toString() })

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
