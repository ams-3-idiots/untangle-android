package com.untangle.feature.plan.data.mapper

import com.untangle.core.database.model.EventEntity
import com.untangle.feature.plan.domain.model.PlanCalendarEvent
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset

// 남긴 회차는 끈 뒤 맞춘 상태가 없어 자기 행에 옮겨 둔 색을 쓴다.
internal fun EventEntity.toPlanCalendarEvent(zone: ZoneId, linkedColor: Int?, isLinkedWritable: Boolean): PlanCalendarEvent {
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
        color = if (isRetained) retainedColor else linkedColor,
        isRecurring = isRecurring,
        isWritable = isLinkedWritable && !isRetained,
        isRetained = isRetained,
    )
}
