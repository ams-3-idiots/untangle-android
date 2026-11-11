package com.untangle.core.calendar

import android.accounts.Account
import android.content.ContentResolver
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.provider.CalendarContract
import android.provider.CalendarContract.Events
import androidx.core.database.getIntOrNull
import androidx.core.database.getLongOrNull
import com.untangle.core.calendar.model.CalendarInfo
import com.untangle.core.calendar.model.DeleteScope
import com.untangle.core.calendar.model.EventChange
import com.untangle.core.calendar.model.EventKey
import com.untangle.core.calendar.model.ProviderInstance
import com.untangle.core.calendar.model.TimeRange
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 쓰기는 회차가 없으면 [CalendarEventNotFoundException], 동기화가 꺼져 있으면 [CalendarSyncDisabledException]을 던진다.
 */
class CalendarProviderWriter @Inject constructor(
    @ApplicationContext context: Context,
    private val reader: CalendarProviderReader,
) {
    private val resolver = context.contentResolver

    /** 쓰기 직전에 그 회차의 지금 값을 다시 읽는다. 캘린더나 회차가 없으면 null이다. 비교와 다시 묻기는 부르는 쪽이 한다. */
    suspend fun lookupEvent(info: CalendarInfo, key: EventKey): ProviderInstance? = withContext(Dispatchers.IO) {
        val selectedCalendar = reader.lookupCalendar(info) ?: return@withContext null
        locate(selectedCalendar.info.deviceCalendarId, key)?.instance
    }

    /** 반복 일정이면 그 회차의 예외 회차만 고친다. */
    suspend fun updateEvent(info: CalendarInfo, key: EventKey, change: EventChange) {
        val values = change.toEventValues()
        require(values.size() > 0) { "고칠 항목이 없습니다" }
        write(info) { calendarId ->
            val target = locate(calendarId, key) ?: throw CalendarEventNotFoundException()
            val start = target.start
            val written = when {
                target.exception != null -> updateRow(target.exception.id, values)
                start == null -> updateRow(target.master.id, values)
                // 상태를 넘기지 않으면 제공자가 새 예외 회차를 미정으로 둔다. 바꾸지 않은 끝은 지금 회차의 값으로 둔다.
                else -> insertExceptionEvent(
                    target.master.id,
                    start,
                    ContentValues(values).withStatus(target.master.status).apply {
                        if (!containsKey(Events.DTEND)) put(Events.DTEND, target.instance.endMillis)
                    },
                ) != null
            }
            if (!written) throw CalendarEventNotFoundException()
        }
    }

    /** 반복이 아닌 일정은 [scope]와 관계없이 그 일정을 지운다. */
    suspend fun deleteEvent(info: CalendarInfo, key: EventKey, scope: DeleteScope): Unit = write(info) { calendarId ->
        val target = locate(calendarId, key) ?: throw CalendarEventNotFoundException()
        val start = target.start
        if (start != null && scope == DeleteScope.OCCURRENCE) {
            val canceled = ContentValues().withStatus(Events.STATUS_CANCELED)
            val written = if (target.exception != null) {
                updateRow(target.exception.id, canceled)
            } else {
                insertExceptionEvent(target.master.id, start, canceled) != null
            }
            if (!written) throw CalendarEventNotFoundException()
            return@write
        }
        val masterId = target.master.id
        // 앱이 동기화된 원래 일정을 지우면 제공자는 서버 식별값이 없는 예외 회차만 지우고, 동기화된 예외 회차는
        // 다음 동기화까지 회차로 남긴다. 그래서 예외 회차를 먼저 직접 지운다.
        if (start != null) queryEvents("${Events.ORIGINAL_ID}=?", masterId).forEach { deleteRow(it.id) }
        if (!deleteRow(masterId)) throw CalendarEventNotFoundException()
    }

    private suspend fun <T> write(info: CalendarInfo, block: (calendarId: Long) -> T): T = withContext(Dispatchers.IO) {
        val selectedCalendar = reader.lookupCalendar(info) ?: throw CalendarEventNotFoundException()
        if (!selectedCalendar.isLocal && !isSyncEnabled(info)) throw CalendarSyncDisabledException()
        block(selectedCalendar.info.deviceCalendarId)
    }

    private fun isSyncEnabled(info: CalendarInfo): Boolean =
        ContentResolver.getMasterSyncAutomatically() &&
            ContentResolver.getSyncAutomatically(Account(info.accountName, info.accountType), CalendarContract.AUTHORITY)

    /** [start]는 반복 일정 회차의 원래 시작 시각이고, 반복이 아닌 일정은 null이다. */
    private class Target(val master: EventRow, val exception: EventRow?, val start: Long?, val instance: ProviderInstance)

    /** 예외 회차의 일정 번호로 찾아도 원래 일정에서 다시 찾으므로, 읽은 뒤 생긴 예외 회차도 같은 회차로 찾는다. */
    private fun locate(calendarId: Long, key: EventKey): Target? {
        val row = queryEvent(calendarId, key.eventId) ?: return null
        val master = row.originalId?.let { queryEvent(calendarId, it) } ?: row.takeIf { it.originalId == null } ?: return null
        val start = key.originalStartMillis.takeIf { master.isRecurring }
        if (start == null && key.originalStartMillis != ProviderInstance.ORIGINAL_START_OF_NON_RECURRING_EVENT) return null
        val exception = start?.let {
            queryEvents("${Events.ORIGINAL_ID}=? AND ${Events.ORIGINAL_INSTANCE_TIME}=?", master.id, it).firstOrNull()
        }
        // 예외 회차의 번호는 그 회차의 원래 시작 시각과 함께일 때만 받는다.
        if (exception?.status == Events.STATUS_CANCELED || (row.originalId != null && exception?.id != row.id)) return null
        val shown = exception ?: master
        val begin = exception?.dtStart ?: start ?: master.dtStart
        val instance = reader.queryInstances(calendarId, TimeRange(begin, begin + 1), shown.id)
            .firstOrNull { it.beginMillis == begin } ?: return null
        return Target(master, exception, start, instance)
    }

    private fun queryEvent(calendarId: Long, eventId: Long): EventRow? =
        queryEvents("${Events._ID}=? AND ${Events.CALENDAR_ID}=?", eventId, calendarId).firstOrNull()

    private fun queryEvents(selection: String, vararg args: Any): List<EventRow> =
        resolver.query(Events.CONTENT_URI, EventQuery.PROJECTION, selection, args.map(Any::toString).toTypedArray(), null)
            ?.use { cursor -> cursor.buildList(EventQuery::toModel) }
            ?.filterNot { it.deleted }
            ?: error("캘린더 제공자가 응답하지 않습니다")

    private fun updateRow(eventId: Long, values: ContentValues): Boolean =
        resolver.update(ContentUris.withAppendedId(Events.CONTENT_URI, eventId), values, null, null) > 0

    private fun deleteRow(eventId: Long): Boolean =
        resolver.delete(ContentUris.withAppendedId(Events.CONTENT_URI, eventId), null, null) > 0

    /** 제공자는 예외 회차 삽입에서 허용하지 않는 열(DTEND 등)을 거절하고 끝을 원래 일정의 길이로 다시 계산하므로, 나머지 열은 만든 뒤 고친다. */
    private fun insertExceptionEvent(masterId: Long, originalStart: Long, values: ContentValues): Long? {
        val allowed = ContentValues(values).apply {
            keySet().retainAll(EXCEPTION_INSERT_COLUMNS)
            put(Events.ORIGINAL_INSTANCE_TIME, originalStart)
        }
        val rest = ContentValues(values).apply { keySet().removeAll(EXCEPTION_INSERT_COLUMNS) }
        val exceptionUri = ContentUris.withAppendedId(Events.CONTENT_EXCEPTION_URI, masterId)
        val id = resolver.insert(exceptionUri, allowed)?.let(ContentUris::parseId) ?: return null
        return id.takeIf { rest.size() == 0 || updateRow(id, rest) }
    }

    private class EventRow(
        val id: Long,
        val dtStart: Long,
        val status: Int?,
        val isRecurring: Boolean,
        val originalId: Long?,
        val deleted: Boolean,
    )

    /** 순번은 [PROJECTION]의 열 순서다. 열을 더하거나 옮기면 순번도 함께 고친다. */
    private object EventQuery {
        val PROJECTION = arrayOf(
            Events._ID,
            Events.DTSTART,
            Events.STATUS,
            Events.RRULE,
            Events.RDATE,
            Events.ORIGINAL_ID,
            Events.DELETED,
        )
        const val ID = 0
        const val DTSTART = 1
        const val STATUS = 2
        const val RRULE = 3
        const val RDATE = 4
        const val ORIGINAL_ID = 5
        const val DELETED = 6

        fun toModel(c: Cursor) = EventRow(
            id = c.getLong(ID),
            dtStart = c.getLong(DTSTART),
            status = c.getIntOrNull(STATUS),
            isRecurring = c.text(RRULE) != null || c.text(RDATE) != null,
            originalId = c.getLongOrNull(ORIGINAL_ID),
            deleted = c.getIntOrNull(DELETED) == 1,
        )
    }

    private companion object {
        /** 제공자(`CalendarProvider2.ALLOWED_IN_EXCEPTION`)가 예외 회차 삽입에서 받는 열 가운데 여기서 쓰는 것이다. */
        val EXCEPTION_INSERT_COLUMNS = setOf(
            Events.DTSTART,
            Events.EVENT_TIMEZONE,
            Events.EVENT_END_TIMEZONE,
            Events.DURATION,
            Events.ALL_DAY,
            Events.TITLE,
            Events.EVENT_LOCATION,
            Events.DESCRIPTION,
            Events.AVAILABILITY,
            Events.STATUS,
            Events.UID_2445,
        )
    }
}

private fun ContentValues.withStatus(status: Int?) = apply { put(Events.STATUS, status) }

private fun EventChange.toEventValues() = ContentValues().apply {
    startMillis?.let { put(Events.DTSTART, it) }
    endMillis?.let { put(Events.DTEND, it) }
    title?.let { put(Events.TITLE, it) }
    location?.let { put(Events.EVENT_LOCATION, it) }
    description?.let { put(Events.DESCRIPTION, it) }
}
