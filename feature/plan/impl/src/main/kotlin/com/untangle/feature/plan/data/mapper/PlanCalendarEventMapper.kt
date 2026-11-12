package com.untangle.feature.plan.data.mapper

import com.untangle.core.database.model.EventEntity
import com.untangle.feature.plan.domain.model.PlanCalendarEvent
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset

internal fun EventEntity.toPlanCalendarEvent(zone: ZoneId, color: Int?, isWritable: Boolean): PlanCalendarEvent {
    val wallZone = if (isAllDay) ZoneOffset.UTC else zone
    return PlanCalendarEvent(
        eventId = eventId,
        originalStartMillis = originalStartMillis,
        originalEventId = originalEventId,
        beginMillis = beginMillis,
        endMillis = endMillis,
        start = LocalDateTime.ofInstant(Instant.ofEpochMilli(beginMillis), wallZone),
        end = LocalDateTime.ofInstant(Instant.ofEpochMilli(endMillis), wallZone),
        isAllDay = isAllDay,
        title = title,
        location = location,
        description = description,
        color = color,
        isRecurring = isRecurring,
        isWritable = isWritable,
    )
}
