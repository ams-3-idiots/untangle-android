package com.untangle.feature.chat.data.repository

import com.untangle.core.calendar.CalendarEventNotFoundException
import com.untangle.core.calendar.CalendarNotFoundException
import com.untangle.core.calendar.CalendarProviderReader
import com.untangle.core.calendar.CalendarProviderWriter
import com.untangle.core.calendar.CalendarSyncDisabledException
import com.untangle.core.calendar.model.CalendarInfo
import com.untangle.core.calendar.model.ChangedEvent
import com.untangle.core.calendar.model.DeleteScope
import com.untangle.core.calendar.model.EventKey
import com.untangle.core.database.dao.EventDao
import com.untangle.feature.chat.domain.model.DeviceEvent
import com.untangle.feature.chat.domain.model.EventApplyException
import com.untangle.feature.chat.domain.model.EventApplyException.Reason
import com.untangle.feature.chat.domain.model.EventRef
import com.untangle.feature.chat.domain.model.EventValues
import com.untangle.feature.chat.domain.repository.CalendarEventRepository
import javax.inject.Inject

// core:calendar의 타입은 이 층 밖으로 내보내지 않는다. 권한 없음(SecurityException)은 그대로 던진다.
internal class CalendarEventRepositoryImpl @Inject constructor(
    private val eventDao: EventDao,
    private val calendarProviderReader: CalendarProviderReader,
    private val calendarProviderWriter: CalendarProviderWriter,
) : CalendarEventRepository {

    override suspend fun isLinkedCalendarWritable(): Boolean? = eventDao.getLinkedCalendar()?.isWritable

    override suspend fun lookupEvent(ref: EventRef): DeviceEvent {
        val info = linkedCalendar()
        // 다시 읽기는 캘린더가 없어도 null이라 캘린더를 먼저 가른다.
        calendarProviderReader.lookupCalendar(info) ?: throw EventApplyException(Reason.CALENDAR_MISSING)
        val instance = calendarProviderReader.lookupEvent(info, EventKey(ref.eventId, ref.originalStartMillis, null))
            ?: throw EventApplyException(Reason.EVENT_MISSING)
        return DeviceEvent(
            ref = EventRef(instance.eventId, instance.originalStartMillis),
            originalEventId = instance.originalEventId,
            values = EventValues(instance.beginMillis, instance.endMillis, instance.title, instance.location, instance.description),
        )
    }

    override suspend fun updateEvent(event: DeviceEvent, changes: EventValues): EventRef {
        val change = ChangedEvent(
            key = event.key(),
            startMillis = changes.startMillis,
            endMillis = changes.endMillis,
            title = changes.title,
            location = changes.location,
            description = changes.description,
        )
        val written = write { calendarProviderWriter.updateEvent(linkedCalendar(), change) }
        return EventRef(written.eventId, written.originalStartMillis)
    }

    // TODO(#907): 반복 일정이면 지울 범위를 묻는다. 지금은 그 회차 하나만 지운다.
    override suspend fun deleteEvent(event: DeviceEvent) {
        write { calendarProviderWriter.deleteEvent(linkedCalendar(), event.key(), DeleteScope.OCCURRENCE) }
    }

    private suspend fun linkedCalendar(): CalendarInfo {
        val link = eventDao.getLinkedCalendar() ?: throw EventApplyException(Reason.CALENDAR_MISSING)
        return CalendarInfo(link.accountName, link.accountType, link.calendarSyncId, link.calendarId)
    }

    private inline fun <T> write(block: () -> T): T = try {
        block()
    } catch (e: CalendarNotFoundException) {
        throw EventApplyException(Reason.CALENDAR_MISSING)
    } catch (e: CalendarEventNotFoundException) {
        throw EventApplyException(Reason.EVENT_MISSING)
    } catch (e: CalendarSyncDisabledException) {
        throw EventApplyException(Reason.SYNC_OFF)
    }
}

private fun DeviceEvent.key() = EventKey(ref.eventId, ref.originalStartMillis, originalEventId)
