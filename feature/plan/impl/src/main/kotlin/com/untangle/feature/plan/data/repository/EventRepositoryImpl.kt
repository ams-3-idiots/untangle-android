package com.untangle.feature.plan.data.repository

import com.untangle.core.analytics.crash.api.CrashReporter
import com.untangle.core.calendar.CalendarEventNotFoundException
import com.untangle.core.calendar.CalendarNotFoundException
import com.untangle.core.calendar.CalendarProviderWriter
import com.untangle.core.calendar.CalendarSyncDisabledException
import com.untangle.core.calendar.model.CalendarInfo
import com.untangle.core.calendar.model.ChangedEvent
import com.untangle.core.calendar.model.EventKey
import com.untangle.core.database.dao.EventDao
import com.untangle.core.database.retryOnError
import com.untangle.feature.plan.data.mapper.toPlanCalendarEvent
import com.untangle.feature.plan.domain.model.PlanCalendarEvent
import com.untangle.feature.plan.domain.model.PlanCalendarEventRef
import com.untangle.feature.plan.domain.model.PlanCalendarWriteException
import com.untangle.feature.plan.domain.model.PlanCalendarWriteException.Reason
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
    private val calendarProviderWriter: CalendarProviderWriter,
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
            val linked = if (link != null && inRange) LinkedCalendar(link.calendarId, state?.calendarColor, link.isWritable) else null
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
                        .map { it.toPlanCalendarEvent(query.zone, query.linked?.color, query.linked?.isWritable == true) }
                        .filter { it.touches(day) }
                        .sortedWith(compareBy({ it.beginMillis }, { it.eventId }))
                }
            }
            .retryOnError(crashReporter::recordException)

    override suspend fun setEventTime(ref: PlanCalendarEventRef, beginMillis: Long, endMillis: Long): PlanCalendarEventRef {
        val link = eventDao.getLinkedCalendar() ?: throw PlanCalendarWriteException(Reason.CALENDAR_MISSING)
        val info = CalendarInfo(link.accountName, link.accountType, link.calendarSyncId, link.calendarId)
        val key = EventKey(ref.eventId, ref.originalStartMillis, ref.originalEventId)
        // core:calendar의 타입은 이 층 밖으로 내보내지 않는다. 권한 없음(SecurityException)은 그대로 던진다.
        val written = try {
            calendarProviderWriter.updateEvent(info, ChangedEvent(key, startMillis = beginMillis, endMillis = endMillis))
        } catch (e: CalendarNotFoundException) {
            throw PlanCalendarWriteException(Reason.CALENDAR_MISSING, e)
        } catch (e: CalendarEventNotFoundException) {
            throw PlanCalendarWriteException(Reason.EVENT_MISSING, e)
        } catch (e: CalendarSyncDisabledException) {
            throw PlanCalendarWriteException(Reason.SYNC_OFF, e)
        }
        return PlanCalendarEventRef(written.eventId, written.originalStartMillis, written.originalEventId)
    }

    private data class LinkedCalendar(val calendarId: Long, val color: Int?, val isWritable: Boolean)

    private data class EventQuery(val linked: LinkedCalendar?, val zone: ZoneId, val dayStart: Long, val dayEnd: Long)

    private companion object {
        val DAY_MILLIS = ChronoUnit.DAYS.duration.toMillis()
    }
}

private fun PlanCalendarEvent.touches(day: LocalDate): Boolean =
    start < day.plusDays(1).atStartOfDay() && (end > day.atStartOfDay() || start == end && start.toLocalDate() == day)
