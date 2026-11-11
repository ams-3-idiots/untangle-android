package com.untangle.core.calendar

import android.content.ContentUris
import android.content.Context
import android.database.Cursor
import android.provider.CalendarContract
import android.provider.CalendarContract.Calendars
import android.provider.CalendarContract.Events
import android.provider.CalendarContract.Instances
import androidx.core.database.getIntOrNull
import androidx.core.database.getLongOrNull
import androidx.core.database.getStringOrNull
import com.untangle.core.calendar.model.CalendarInfo
import com.untangle.core.calendar.model.EventKey
import com.untangle.core.calendar.model.ProviderCalendar
import com.untangle.core.calendar.model.ProviderInstance
import com.untangle.core.calendar.model.TimeRange
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class CalendarProviderReader @Inject constructor(
    @ApplicationContext context: Context,
) {
    private val resolver = context.contentResolver

    suspend fun loadCalendars(): List<ProviderCalendar> = withContext(Dispatchers.IO) { queryCalendars() }

    suspend fun lookupCalendar(info: CalendarInfo): ProviderCalendar? = withContext(Dispatchers.IO) {
        val isLocal = info.accountType == CalendarContract.ACCOUNT_TYPE_LOCAL
        if (!isLocal && info.calendarSyncId == null) return@withContext null
        queryCalendars().firstOrNull {
            it.info.accountName == info.accountName &&
                it.info.accountType == info.accountType &&
                if (isLocal) it.info.deviceCalendarId == info.deviceCalendarId else it.info.calendarSyncId == info.calendarSyncId
        }
    }

    suspend fun loadInstances(info: CalendarInfo, range: TimeRange): List<ProviderInstance>? =
        withContext(Dispatchers.IO) {
            val selectedCalendar = lookupCalendar(info) ?: return@withContext null
            queryInstances(selectedCalendar.info.deviceCalendarId, range)
        }

    /** 쓰기 직전에 그 회차의 지금 값을 다시 읽는다. 캘린더나 회차가 없으면 null이다. 비교와 다시 묻기는 부르는 쪽이 한다. */
    suspend fun lookupEvent(info: CalendarInfo, key: EventKey): ProviderInstance? = withContext(Dispatchers.IO) {
        val selectedCalendar = lookupCalendar(info) ?: return@withContext null
        locate(selectedCalendar.info.deviceCalendarId, key)?.instance
    }

    /** [start]는 반복 일정 회차의 원래 시작 시각이고, 반복이 아닌 일정은 null이다. */
    internal class Target(val master: EventRow, val exception: EventRow?, val start: Long?, val instance: ProviderInstance)

    /** 예외 회차의 일정 번호로 찾아도 원래 일정에서 다시 찾으므로, 읽은 뒤 생긴 예외 회차도 같은 회차로 찾는다. */
    internal fun locate(calendarId: Long, key: EventKey): Target? {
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
        val instance = queryInstance(calendarId, shown.id, exception?.dtStart ?: start ?: master.dtStart) ?: return null
        return Target(master, exception, start, instance)
    }

    private fun queryEvent(calendarId: Long, eventId: Long): EventRow? =
        queryEvents("${Events._ID}=? AND ${Events.CALENDAR_ID}=?", eventId, calendarId).firstOrNull()

    internal fun queryEvents(selection: String, vararg args: Any): List<EventRow> =
        resolver.query(Events.CONTENT_URI, EventQuery.PROJECTION, selection, args.map(Any::toString).toTypedArray(), null)
            ?.use { cursor -> cursor.buildList(EventQuery::toModel) }
            ?.filterNot { it.deleted }
            ?: error("캘린더 제공자가 응답하지 않습니다")

    private fun queryCalendars(): List<ProviderCalendar> =
        resolver.query(Calendars.CONTENT_URI, CalendarQuery.PROJECTION, null, null, null)
            ?.use { cursor -> cursor.buildList(CalendarQuery::toModel) }
            ?: error("캘린더 제공자가 응답하지 않습니다")

    /** [eventId] 일정의 회차 가운데 [beginMillis]에 시작하는 것이다. 그 시각에 걸친 다른 일정의 회차는 거른다. */
    private fun queryInstance(calendarId: Long, eventId: Long, beginMillis: Long): ProviderInstance? =
        queryInstances(calendarId, TimeRange(beginMillis, beginMillis + 1), eventId).firstOrNull { it.beginMillis == beginMillis }

    private fun queryInstances(calendarId: Long, range: TimeRange, eventId: Long? = null): List<ProviderInstance> {
        val uri = Instances.CONTENT_URI.buildUpon()
            .also { ContentUris.appendId(it, range.startMillis) }
            .also { ContentUris.appendId(it, range.endMillisExclusive - 1) }
            .build()
        return resolver.query(
            uri,
            InstanceQuery.PROJECTION,
            InstanceQuery.SELECTION + if (eventId != null) " AND ${Instances.EVENT_ID}=?" else "",
            listOfNotNull(calendarId, eventId).map(Long::toString).toTypedArray(),
            InstanceQuery.SORT_ORDER,
        )?.use { cursor -> cursor.buildList(InstanceQuery::toModel) }
            ?.filter { it.endMillis > range.startMillis || it.beginMillis == range.startMillis }
            ?: error("캘린더 제공자가 응답하지 않습니다")
    }

    internal class EventRow(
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

    private object CalendarQuery {
        val PROJECTION = arrayOf(
            Calendars._ID,
            Calendars.ACCOUNT_NAME,
            Calendars.ACCOUNT_TYPE,
            Calendars.CAL_SYNC1,
            Calendars._SYNC_ID,
            Calendars.CALENDAR_DISPLAY_NAME,
            Calendars.CALENDAR_COLOR,
            Calendars.CALENDAR_ACCESS_LEVEL,
            Calendars.IS_PRIMARY,
            Calendars.DELETED,
        )
        const val ID = 0
        const val ACCOUNT_NAME = 1
        const val ACCOUNT_TYPE = 2
        const val CAL_SYNC1 = 3
        const val SYNC_ID = 4
        const val DISPLAY_NAME = 5
        const val COLOR = 6
        const val ACCESS_LEVEL = 7
        const val IS_PRIMARY = 8
        const val DELETED = 9
        private const val ACCOUNT_TYPE_GOOGLE = "com.google"

        fun toModel(c: Cursor): ProviderCalendar? {
            val accessLevel = c.getIntOrNull(ACCESS_LEVEL) ?: Calendars.CAL_ACCESS_NONE
            if (accessLevel < Calendars.CAL_ACCESS_READ || c.getIntOrNull(DELETED) == 1) return null
            val accountType = c.text(ACCOUNT_TYPE) ?: return null
            return ProviderCalendar(
                info = CalendarInfo(
                    accountName = c.text(ACCOUNT_NAME) ?: return null,
                    accountType = accountType,
                    calendarSyncId = when (accountType) {
                        CalendarContract.ACCOUNT_TYPE_LOCAL -> null
                        ACCOUNT_TYPE_GOOGLE -> c.text(CAL_SYNC1)
                        else -> c.text(SYNC_ID)
                    },
                    deviceCalendarId = c.getLong(ID),
                ),
                displayName = c.text(DISPLAY_NAME),
                color = c.getIntOrNull(COLOR),
                isWritable = accessLevel >= Calendars.CAL_ACCESS_CONTRIBUTOR,
                isLocal = accountType == CalendarContract.ACCOUNT_TYPE_LOCAL,
                isPrimary = c.getIntOrNull(IS_PRIMARY) == 1,
            )
        }
    }

    private object InstanceQuery {
        val PROJECTION = arrayOf(
            Instances.EVENT_ID,
            Instances.BEGIN,
            Instances.END,
            Instances.ALL_DAY,
            Instances.EVENT_TIMEZONE,
            Instances.TITLE,
            Instances.EVENT_LOCATION,
            Instances.DESCRIPTION,
            Instances.RRULE,
            Instances.RDATE,
            Instances.ORIGINAL_ID,
            Instances.ORIGINAL_INSTANCE_TIME,
            Instances.UID_2445,
            Events._SYNC_ID,
            Instances.ORIGINAL_SYNC_ID,
        )
        const val EVENT_ID = 0
        const val BEGIN = 1
        const val END = 2
        const val ALL_DAY = 3
        const val TIME_ZONE = 4
        const val TITLE = 5
        const val LOCATION = 6
        const val DESCRIPTION = 7
        const val RRULE = 8
        const val RDATE = 9
        const val ORIGINAL_ID = 10
        const val ORIGINAL_INSTANCE_TIME = 11
        const val UID = 12
        const val SYNC_ID = 13
        const val ORIGINAL_SYNC_ID = 14

        const val SELECTION = "${Instances.CALENDAR_ID}=?"

        const val SORT_ORDER = "${Instances.EVENT_ID}, ${Instances.BEGIN}"

        fun toModel(c: Cursor): ProviderInstance {
            val begin = c.getLong(BEGIN)
            val rrule = c.text(RRULE)
            val originalId = c.getLongOrNull(ORIGINAL_ID)
            val isRecurring = rrule != null || c.text(RDATE) != null || originalId != null
            return ProviderInstance(
                eventId = c.getLong(EVENT_ID),
                beginMillis = begin,
                endMillis = c.getLong(END),
                isAllDay = c.getIntOrNull(ALL_DAY) == 1,
                timeZone = c.text(TIME_ZONE),
                originalStartMillis = c.getLongOrNull(ORIGINAL_INSTANCE_TIME)
                    ?: if (isRecurring) begin else ProviderInstance.ORIGINAL_START_OF_NON_RECURRING_EVENT,
                originalEventId = originalId,
                iCalUid = c.text(UID),
                syncId = c.text(SYNC_ID),
                originalSyncId = c.text(ORIGINAL_SYNC_ID),
                title = c.text(TITLE),
                location = c.text(LOCATION),
                description = c.text(DESCRIPTION),
                rrule = rrule,
            )
        }
    }
}

internal fun <T : Any> Cursor.buildList(toModel: (Cursor) -> T?): List<T> {
    val cursor = this
    return kotlin.collections.buildList { while (cursor.moveToNext()) toModel(cursor)?.let(::add) }
}

internal fun Cursor.text(index: Int): String? = getStringOrNull(index)?.takeIf(String::isNotBlank)

