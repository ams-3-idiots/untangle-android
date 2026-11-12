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
import com.untangle.core.database.model.EventEntity
import com.untangle.core.database.retryOnError
import com.untangle.feature.plan.domain.model.PlanCalendarEvent
import com.untangle.feature.plan.domain.model.PlanCalendarEventRef
import com.untangle.feature.plan.domain.model.PlanCalendarWriteException
import com.untangle.feature.plan.domain.model.PlanCalendarWriteException.Reason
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
    private val calendarProviderWriter: CalendarProviderWriter,
    private val crashReporter: CrashReporter,
) : PlanCalendarRepository {

    override fun observeEvents(day: LocalDate): Flow<List<PlanCalendarEvent>> {
        val zone = ZoneId.systemDefault()
        val dayStart = day.atStartOfDay(zone).toInstant().toEpochMilli()
        val dayEnd = day.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        return combine(eventDao.observeCalendarLink(), eventDao.observeSyncState()) { link, state ->
            val inRange = state != null && dayStart >= state.rangeStartMillis && dayEnd <= state.rangeEndMillis
            if (link != null && inRange) EventQuery(link.calendarId, state?.calendarColor, link.isWritable) else null
        }
            .distinctUntilChanged()
            .flatMapLatest { query ->
                if (query == null) {
                    flowOf(emptyList())
                } else {
                    // 종일 일정은 UTC 날짜라 기기 시간대의 하루와 최대 하루 어긋난다. 넓게 읽고 날짜로 거른다.
                    eventDao.observeEventsOverlapping(dayStart - DAY_MILLIS, dayEnd + DAY_MILLIS, query.calendarId)
                        .map { rows ->
                            rows.map { it.toPlanCalendarEvent(zone, query.color, query.isWritable) }.filter { it.touches(day) }
                        }
                }
            }
            .retryOnError(crashReporter::recordException)
    }

    override suspend fun setEventTime(ref: PlanCalendarEventRef, beginMillis: Long, endMillis: Long): PlanCalendarEventRef {
        val link = eventDao.getCalendarLink() ?: throw PlanCalendarWriteException(Reason.CALENDAR_MISSING)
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

    private data class EventQuery(val calendarId: Long, val color: Int?, val isWritable: Boolean)

    private companion object {
        val DAY_MILLIS = ChronoUnit.DAYS.duration.toMillis()
    }
}

private fun EventEntity.toPlanCalendarEvent(zone: ZoneId, color: Int?, isWritable: Boolean): PlanCalendarEvent {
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
        isWritable = isWritable,
    )
}

private fun PlanCalendarEvent.touches(day: LocalDate): Boolean =
    start < day.plusDays(1).atStartOfDay() && (end > day.atStartOfDay() || start == end && start.toLocalDate() == day)
