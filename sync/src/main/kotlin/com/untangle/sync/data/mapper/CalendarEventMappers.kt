package com.untangle.sync.data.mapper

import com.untangle.core.calendar.model.CalendarInfo
import com.untangle.core.calendar.model.ProviderInstance
import com.untangle.core.database.model.CalendarLinkEntity
import com.untangle.core.database.model.EventEntity
import com.untangle.sync.util.eventToHash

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
    return row.copy(contentHash = eventToHash(row))
}
