package com.untangle.feature.plan.data.repository

import com.untangle.core.analytics.crash.api.CrashReporter
import com.untangle.core.database.dao.EventDao
import com.untangle.core.database.model.EventEntity
import com.untangle.core.database.retryOnError
import com.untangle.feature.plan.domain.model.PlanCalendarEvent
import com.untangle.feature.plan.domain.repository.PlanCalendarRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit
import javax.inject.Inject

@OptIn(ExperimentalCoroutinesApi::class)
internal class PlanCalendarRepositoryImpl @Inject constructor(
    private val eventDao: EventDao,
    private val crashReporter: CrashReporter,
) : PlanCalendarRepository {

    // 시간대는 사본 상태가 바뀔 때마다 다시 읽는다. 시간대가 바뀌면 맞추기가 사본 기간을 새 시간대로 다시 쓰므로 그때 하루 경계와 시각 변환이 따라온다.
    override fun observeEvents(day: LocalDate): Flow<List<PlanCalendarEvent>> =
        combine(eventDao.observeCalendarLink(), eventDao.observeSyncState()) { link, state ->
            val zone = ZoneId.systemDefault()
            val dayStart = day.atStartOfDay(zone).toInstant().toEpochMilli()
            val dayEnd = day.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
            val inRange = state != null && dayStart >= state.rangeStartMillis && dayEnd <= state.rangeEndMillis
            if (link != null && inRange) EventQuery(link.calendarId, state?.calendarColor, zone, dayStart, dayEnd) else null
        }
            .distinctUntilChanged()
            .flatMapLatest { query ->
                if (query == null) {
                    flowOf(emptyList())
                } else {
                    // 종일 일정은 UTC 날짜라 기기 시간대의 하루와 최대 하루 어긋난다. 넓게 읽고 날짜로 거른다.
                    eventDao.observeEventsOverlapping(query.dayStart - DAY_MILLIS, query.dayEnd + DAY_MILLIS, query.calendarId)
                        .map { rows ->
                            rows.map { it.toPlanCalendarEvent(query.zone, query.color) }.filter { it.touches(day) }
                        }
                }
            }
            .retryOnError(crashReporter::recordException)

    private data class EventQuery(val calendarId: Long, val color: Int?, val zone: ZoneId, val dayStart: Long, val dayEnd: Long)

    private companion object {
        val DAY_MILLIS = ChronoUnit.DAYS.duration.toMillis()
    }
}

private fun EventEntity.toPlanCalendarEvent(zone: ZoneId, color: Int?): PlanCalendarEvent {
    val wallZone = if (isAllDay) ZoneOffset.UTC else zone
    return PlanCalendarEvent(
        eventId = eventId,
        originalStartMillis = originalStartMillis,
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
    )
}

private fun PlanCalendarEvent.touches(day: LocalDate): Boolean =
    start < day.plusDays(1).atStartOfDay() && (end > day.atStartOfDay() || start == end && start.toLocalDate() == day)
