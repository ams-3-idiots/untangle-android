package com.untangle.core.calendar

import android.accounts.Account
import android.content.ContentResolver
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.DatabaseUtils
import android.provider.CalendarContract
import android.provider.CalendarContract.Calendars
import android.provider.CalendarContract.Events
import android.provider.CalendarContract.Instances
import android.provider.CalendarContract.Reminders
import androidx.core.database.getIntOrNull
import androidx.core.database.getLongOrNull
import androidx.core.database.getStringOrNull
import com.untangle.core.calendar.model.CalendarInfo
import com.untangle.core.calendar.model.DeleteScope
import com.untangle.core.calendar.model.DeletedEvent
import com.untangle.core.calendar.model.EventChange
import com.untangle.core.calendar.model.EventKey
import com.untangle.core.calendar.model.EventSnapshot
import com.untangle.core.calendar.model.OccurrenceDeletion
import com.untangle.core.calendar.model.ProviderCalendar
import com.untangle.core.calendar.model.ProviderInstance
import com.untangle.core.calendar.model.TimeRange
import com.untangle.core.calendar.model.WholeDeletion
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 쓰기는 회차가 없으면 [CalendarEventNotFoundException], 동기화가 꺼져 있으면 [CalendarSyncDisabledException]을 던진다.
 */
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

    /** 반복이 아닌 일정은 [scope]와 관계없이 그 일정을 지운다. 결과는 풀거나 고치지 않고 [restoreEvent]에 넘긴다. */
    suspend fun deleteEvent(info: CalendarInfo, key: EventKey, scope: DeleteScope): DeletedEvent = write(info) { calendarId ->
        val target = locate(calendarId, key) ?: throw CalendarEventNotFoundException()
        val start = target.start
        if (start != null && scope == DeleteScope.OCCURRENCE) {
            val canceled = ContentValues().withStatus(Events.STATUS_CANCELED)
            val deleted = if (target.exception != null) {
                OccurrenceDeletion(info, target.exception.id, target.exception.status, created = false)
                    .takeIf { updateRow(target.exception.id, canceled) }
            } else {
                insertExceptionEvent(target.master.id, start, canceled)
                    ?.let { OccurrenceDeletion(info, it, status = null, created = true) }
            }
            return@write deleted ?: throw CalendarEventNotFoundException()
        }
        val masterId = target.master.id
        val deleted = WholeDeletion(
            info = info,
            event = snapshots("${Events._ID}=?", masterId).singleOrNull() ?: throw CalendarEventNotFoundException(),
            exceptions = if (start != null) snapshots("${Events.ORIGINAL_ID}=?", masterId) else emptyList(),
        )
        // 앱이 동기화된 원래 일정을 지우면 제공자는 서버 식별값이 없는 예외 회차만 지우고, 동기화된 예외 회차는
        // 다음 동기화까지 회차로 남긴다. 그래서 예외 회차를 먼저 직접 지운다.
        deleted.exceptions.forEach { deleteRow(it.values.getAsLong(Events._ID)) }
        if (!deleteRow(masterId)) throw CalendarEventNotFoundException()
        deleted
    }

    /** 일정을 새로 만드는 유일한 길이다. 참석자는 되살리지 않는다. */
    suspend fun restoreEvent(info: CalendarInfo, deleted: DeletedEvent): Unit = write(info) { calendarId ->
        when (deleted) {
            is OccurrenceDeletion -> {
                if (deleted.info != info) throw CalendarEventNotFoundException()
                // 지울 때 만든 예외 회차는 남기면 이후 반복 일정의 변경을 따르지 않으므로 지운다.
                val restored = if (deleted.created) {
                    deleteRow(deleted.exceptionId)
                } else {
                    updateRow(deleted.exceptionId, ContentValues().withStatus(deleted.status))
                }
                if (!restored) throw CalendarEventNotFoundException()
            }
            is WholeDeletion -> {
                if (deleted.info != info) throw CalendarEventNotFoundException()
                val event = deleted.event.values.insertable().apply { put(Events.CALENDAR_ID, calendarId) }
                val id = resolver.insert(Events.CONTENT_URI, event)?.let(ContentUris::parseId)
                    ?: error("캘린더 제공자가 응답하지 않습니다")
                // 일부만 되살아난 일정이 남지 않도록, 실패하면 만든 일정을 지운다. 새 일정은 서버 식별값이 없어
                // 제공자가 그 예외 회차까지 함께 지운다.
                runCatching {
                    replaceReminders(id, deleted.event.reminders)
                    deleted.exceptions.forEach { exception ->
                        val values = exception.values.insertable()
                        val originalStart = values.getAsLong(Events.ORIGINAL_INSTANCE_TIME)
                        values.remove(Events.ORIGINAL_INSTANCE_TIME)
                        val exceptionId = insertExceptionEvent(id, originalStart, values) ?: error("예외 회차를 다시 만들지 못했습니다")
                        // 제공자는 새 예외 회차에 원래 일정의 알림을 복사한다.
                        replaceReminders(exceptionId, exception.reminders)
                    }
                }.onFailure {
                    deleteRow(id)
                    throw it
                }
            }
        }
    }

    private fun queryCalendars(): List<ProviderCalendar> =
        resolver.query(Calendars.CONTENT_URI, CalendarQuery.PROJECTION, null, null, null)
            ?.use { cursor -> cursor.buildList(CalendarQuery::toModel) }
            ?: error("캘린더 제공자가 응답하지 않습니다")

    private suspend fun <T> write(info: CalendarInfo, block: (calendarId: Long) -> T): T = withContext(Dispatchers.IO) {
        val selectedCalendar = lookupCalendar(info) ?: throw CalendarEventNotFoundException()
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
        val instance = queryInstance(calendarId, shown.id, exception?.dtStart ?: start ?: master.dtStart)
            ?: return null
        return Target(master, exception, start, instance)
    }

    private fun queryEvent(calendarId: Long, eventId: Long): EventRow? =
        queryEvents("${Events._ID}=? AND ${Events.CALENDAR_ID}=?", eventId, calendarId).firstOrNull()

    private fun queryEvents(selection: String, vararg args: Any): List<EventRow> =
        resolver.query(Events.CONTENT_URI, EventQuery.PROJECTION, selection, args.strings(), null)
            ?.use { cursor -> cursor.buildList(EventQuery::toModel) }
            ?.filterNot { it.deleted }
            ?: error("캘린더 제공자가 응답하지 않습니다")

    private fun queryInstance(calendarId: Long, eventId: Long, begin: Long): ProviderInstance? =
        queryInstances(calendarId, TimeRange(begin, begin + 1), eventId).firstOrNull { it.beginMillis == begin }

    /** 읽지 못하면 되살릴 값 없이 지우지 않도록 던진다. */
    private fun snapshots(selection: String, vararg args: Any): List<EventSnapshot> =
        resolver.query(Events.CONTENT_URI, SnapshotQuery.PROJECTION, selection, args.strings(), null)
            ?.use { cursor -> cursor.buildList(Cursor::toContentValues) }
            ?.filterNot { it.getAsInteger(Events.DELETED) == 1 }
            ?.map { EventSnapshot(it, loadReminders(it.getAsLong(Events._ID))) }
            ?: error("캘린더 제공자가 응답하지 않습니다")

    private fun loadReminders(eventId: Long): List<ContentValues> =
        resolver.query(
            Reminders.CONTENT_URI,
            arrayOf(Reminders.MINUTES, Reminders.METHOD),
            "${Reminders.EVENT_ID}=?",
            arrayOf(eventId.toString()),
            null,
        )?.use { cursor -> cursor.buildList(Cursor::toContentValues) } ?: error("캘린더 제공자가 응답하지 않습니다")

    private fun replaceReminders(eventId: Long, reminders: List<ContentValues>) {
        resolver.delete(Reminders.CONTENT_URI, "${Reminders.EVENT_ID}=?", arrayOf(eventId.toString()))
        reminders.forEach {
            resolver.insert(Reminders.CONTENT_URI, ContentValues(it).apply { put(Reminders.EVENT_ID, eventId) })
                ?: error("알림을 다시 쓰지 못했습니다")
        }
    }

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

    /** 되살릴 값으로 행을 열 이름째 [ContentValues]에 담으므로 순번이 없다. */
    private object SnapshotQuery {
        val PROJECTION = arrayOf(
            Events._ID,
            Events.DTSTART,
            Events.DTEND,
            Events.DURATION,
            Events.ALL_DAY,
            Events.EVENT_TIMEZONE,
            Events.EVENT_END_TIMEZONE,
            Events.TITLE,
            Events.EVENT_LOCATION,
            Events.DESCRIPTION,
            Events.AVAILABILITY,
            Events.EVENT_COLOR,
            Events.EVENT_COLOR_KEY,
            Events.RRULE,
            Events.RDATE,
            Events.EXRULE,
            Events.EXDATE,
            Events.UID_2445,
            Events.STATUS,
            Events.ORIGINAL_INSTANCE_TIME,
            Events.DELETED,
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

private fun <T : Any> Cursor.buildList(toModel: (Cursor) -> T?): List<T> {
    val cursor = this
    return kotlin.collections.buildList { while (cursor.moveToNext()) toModel(cursor)?.let(::add) }
}

private fun Cursor.text(index: Int): String? = getStringOrNull(index)?.takeIf(String::isNotBlank)

private fun Array<out Any>.strings(): Array<String> = map(Any::toString).toTypedArray()

private fun Cursor.toContentValues() = ContentValues().also { DatabaseUtils.cursorRowToContentValues(this, it) }

/** 반복 일정은 DTEND와 DURATION을 함께 넣을 수 없다. */
private fun ContentValues.insertable() = ContentValues().also { out ->
    // ArrayMap의 항목 객체는 순회가 끝나면 값을 잃으므로 키로 꺼낸다.
    keySet().filter { getAsString(it) != null && it != Events._ID && it != Events.DELETED }
        .forEach { out.put(it, getAsString(it)) }
    if (out.containsKey(Events.DURATION)) out.remove(Events.DTEND)
}

private fun ContentValues.withStatus(status: Int?) = apply { put(Events.STATUS, status) }

private fun EventChange.toEventValues() = ContentValues().apply {
    startMillis?.let { put(Events.DTSTART, it) }
    endMillis?.let { put(Events.DTEND, it) }
    title?.let { put(Events.TITLE, it) }
    location?.let { put(Events.EVENT_LOCATION, it) }
    description?.let { put(Events.DESCRIPTION, it) }
}
