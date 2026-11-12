package com.untangle.feature.plan.data.repository

import com.untangle.core.analytics.crash.api.CrashReporter
import com.untangle.core.database.dao.EventDao
import com.untangle.core.database.retryOnError
import com.untangle.feature.plan.data.mapper.toPlanCalendarEvent
import com.untangle.feature.plan.domain.model.PlanCalendarEvent
import com.untangle.feature.plan.domain.repository.EventRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import javax.inject.Inject

@OptIn(ExperimentalCoroutinesApi::class)
internal class EventRepositoryImpl @Inject constructor(
    private val eventDao: EventDao,
    private val crashReporter: CrashReporter,
) : EventRepository {

    // 시간대는 사본 상태가 바뀔 때마다 다시 읽는다. 시간대가 바뀌면 맞추기가 사본 기간을 새 시간대로 다시 쓰므로 그때 하루 경계와 시각 변환이 따라온다.
    // 연동을 끌 때 남긴 회차는 연결·맞춘 기간과 관계없이 함께 그린다.
    override fun observeEvents(day: LocalDate): Flow<List<PlanCalendarEvent>> =
        combine(eventDao.observeCalendarLink(), eventDao.observeSyncState()) { link, state ->
            val zone = ZoneId.systemDefault()
            val dayStart = day.atStartOfDay(zone).toInstant().toEpochMilli()
            val dayEnd = day.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
            val inRange = state != null && dayStart >= state.rangeStartMillis && dayEnd <= state.rangeEndMillis
            val linked = if (link != null && inRange) LinkedCalendar(link.calendarId, state?.calendarColor) else null
            EventQuery(linked, zone, dayStart, dayEnd)
        }
            .distinctUntilChanged()
            .flatMapLatest { query ->
                // 종일 일정은 UTC 날짜라 기기 시간대의 하루와 최대 하루 어긋난다. 넓게 읽고 날짜로 거른다.
                val from = query.dayStart - DAY_MILLIS
                val to = query.dayEnd + DAY_MILLIS
                val linkedRows = query.linked?.let { eventDao.observeEventsOverlapping(from, to, it.calendarId) } ?: flowOf(emptyList())
                combine(linkedRows, eventDao.observeRetainedEventsOverlapping(from, to)) { linked, retained ->
                    (linked + retained)
                        .map { it.toPlanCalendarEvent(query.zone, query.linked?.color) }
                        .filter { it.touches(day) }
                        .sortedWith(compareBy({ it.beginMillis }, { it.eventId }))
                }
            }
            .retryOnError(crashReporter::recordException)

    private data class LinkedCalendar(val calendarId: Long, val color: Int?)

    private data class EventQuery(val linked: LinkedCalendar?, val zone: ZoneId, val dayStart: Long, val dayEnd: Long)

    private companion object {
        val DAY_MILLIS = ChronoUnit.DAYS.duration.toMillis()
    }
}

private fun PlanCalendarEvent.touches(day: LocalDate): Boolean =
    start < day.plusDays(1).atStartOfDay() && (end > day.atStartOfDay() || start == end && start.toLocalDate() == day)
