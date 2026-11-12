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

    override fun observeEvents(day: LocalDate): Flow<List<PlanCalendarEvent>> =
        observeEventsByDay(day, day).map { it[day].orEmpty() }

    override fun observeDaysWithEvents(from: LocalDate, to: LocalDate): Flow<Set<LocalDate>> =
        observeEventsByDay(from, to).map { it.keys }

    // 시간대는 사본 상태가 바뀔 때마다 다시 읽는다. 시간대가 바뀌면 맞추기가 사본 기간을 새 시간대로 다시 쓰므로 그때 하루 경계와 시각 변환이 따라온다.
    // 연결한 캘린더의 회차는 맞춘 기간 안의 날에만 내고, 연동을 끌 때 남긴 회차는 연결·맞춘 기간과 관계없이 낸다.
    private fun observeEventsByDay(from: LocalDate, to: LocalDate): Flow<Map<LocalDate, List<PlanCalendarEvent>>> =
        combine(eventDao.observeCalendarLink(), eventDao.observeSyncState()) { link, state ->
            val linked = if (link != null && state != null) {
                LinkedCalendar(link.calendarId, state.calendarColor, link.isWritable, state.rangeStartMillis, state.rangeEndMillis)
            } else {
                null
            }
            EventQuery(linked, ZoneId.systemDefault())
        }
            .distinctUntilChanged()
            .flatMapLatest { query ->
                val days = generateSequence(from) { it.plusDays(1) }.takeWhile { it <= to }.toList()
                // 종일 일정은 UTC 날짜라 기기 시간대의 하루와 최대 하루 어긋난다. 넓게 읽고 날짜로 거른다.
                val fromMillis = from.startMillis(query.zone) - DAY_MILLIS
                val toMillis = to.plusDays(1).startMillis(query.zone) + DAY_MILLIS
                val linkedRows = query.linked
                    ?.takeIf { days.any(query::isSynced) }
                    ?.let { eventDao.observeEventsOverlapping(fromMillis, toMillis, it.calendarId) }
                    ?: flowOf(emptyList())
                combine(linkedRows, eventDao.observeRetainedEventsOverlapping(fromMillis, toMillis)) { linked, retained ->
                    val events = (linked + retained)
                        .map { it.toPlanCalendarEvent(query.zone, query.linked?.color, query.linked?.isWritable == true) }
                        .sortedWith(compareBy({ it.beginMillis }, { it.eventId }))
                    days.associateWith { day -> events.filter { it.touches(day) && (it.isRetained || query.isSynced(day)) } }
                        .filterValues { it.isNotEmpty() }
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

    private data class LinkedCalendar(val calendarId: Long, val color: Int?, val isWritable: Boolean, val rangeStartMillis: Long, val rangeEndMillis: Long)

    private data class EventQuery(val linked: LinkedCalendar?, val zone: ZoneId) {
        fun isSynced(day: LocalDate): Boolean = linked != null &&
            day.startMillis(zone) >= linked.rangeStartMillis && day.plusDays(1).startMillis(zone) <= linked.rangeEndMillis
    }

    private companion object {
        val DAY_MILLIS = ChronoUnit.DAYS.duration.toMillis()
    }
}

private fun LocalDate.startMillis(zone: ZoneId): Long = atStartOfDay(zone).toInstant().toEpochMilli()

private fun PlanCalendarEvent.touches(day: LocalDate): Boolean =
    start < day.plusDays(1).atStartOfDay() && (end > day.atStartOfDay() || start == end && start.toLocalDate() == day)
