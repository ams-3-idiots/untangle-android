package com.untangle.core.calendar

import android.accounts.Account
import android.content.ContentResolver
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.provider.CalendarContract
import android.provider.CalendarContract.Events
import com.untangle.core.calendar.model.CalendarInfo
import com.untangle.core.calendar.model.DeleteScope
import com.untangle.core.calendar.model.ChangedEvent
import com.untangle.core.calendar.model.EventKey
import com.untangle.core.calendar.model.ProviderInstance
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

    /** 반복 일정이면 그 회차의 예외 회차만 고친다. */
    suspend fun updateEvent(info: CalendarInfo, change: ChangedEvent) {
        val values = change.toEventValues()
        require(values.size() > 0) { "고칠 항목이 없습니다" }
        val key = change.key
        write(info) { calendarId ->
            val written = if (key.isMasterOccurrence) {
                // 바꾸지 않은 끝은 지금 회차의 값으로 둔다.
                insertExceptionEvent(calendarId, key) { instance ->
                    ContentValues(values).apply { if (!containsKey(Events.DTEND)) put(Events.DTEND, instance.endMillis) }
                }
            } else {
                patchEvent(calendarId, key, values)
            }
            if (!written) throw CalendarEventNotFoundException()
        }
    }

    /** 반복이 아닌 일정은 [scope]와 관계없이 그 일정을 지운다. */
    suspend fun deleteEvent(info: CalendarInfo, key: EventKey, scope: DeleteScope): Unit = write(info) { calendarId ->
        val canceled = ContentValues().apply { put(Events.STATUS, Events.STATUS_CANCELED) }
        val written = when {
            scope == DeleteScope.SERIES || key.originalStartMillis == ProviderInstance.ORIGINAL_START_OF_NON_RECURRING_EVENT -> {
                val masterId = key.originalEventId ?: key.eventId
                // 앱이 동기화된 원래 일정을 지우면 제공자는 서버 식별값이 없는 예외 회차만 지우고, 동기화된 예외 회차는
                // 다음 동기화까지 회차로 남긴다. 그래서 예외 회차를 먼저 직접 지운다.
                resolver.delete(Events.CONTENT_URI, "$ORIGINAL_ID=? AND $LIVE_IN_CALENDAR", arrayOf("$masterId", "$calendarId"))
                resolver.delete(Events.CONTENT_URI, "$ID=? AND $LIVE_IN_CALENDAR", arrayOf("$masterId", "$calendarId")) > 0
            }
            key.isMasterOccurrence -> insertExceptionEvent(calendarId, key) { canceled }
            else -> patchEvent(calendarId, key, canceled)
        }
        if (!written) throw CalendarEventNotFoundException()
    }

    /**
     * 쓰기와 같은 실패를 쓰지 않고 던지고, 지금 그 회차를 가리키는 키를 돌려준다. 읽은 뒤 예외 회차가 생긴 반복 회차는
     * 예외 회차의 키가 된다.
     */
    internal suspend fun lookupWritableKey(info: CalendarInfo, key: EventKey): EventKey = withContext(Dispatchers.IO) {
        writableCalendarId(info)
        val instance = reader.lookupEvent(info, key) ?: throw CalendarEventNotFoundException()
        EventKey(instance.eventId, instance.originalStartMillis, instance.originalEventId)
    }

    private suspend fun <T> write(info: CalendarInfo, block: (calendarId: Long) -> T): T = withContext(Dispatchers.IO) {
        block(writableCalendarId(info))
    }

    private suspend fun writableCalendarId(info: CalendarInfo): Long {
        val selectedCalendar = reader.lookupCalendar(info) ?: throw CalendarEventNotFoundException()
        if (!selectedCalendar.isLocal && !isSyncEnabled(info)) throw CalendarSyncDisabledException()
        return selectedCalendar.info.deviceCalendarId
    }

    private fun isSyncEnabled(info: CalendarInfo): Boolean =
        ContentResolver.getMasterSyncAutomatically() &&
            ContentResolver.getSyncAutomatically(Account(info.accountName, info.accountType), CalendarContract.AUTHORITY)

    private fun patchEvent(calendarId: Long, key: EventKey, values: ContentValues): Boolean {
        val (selection, args) = when (val masterId = key.originalEventId) {
            null -> "$ID=? AND $LIVE_IN_CALENDAR" to arrayOf("${key.eventId}", "$calendarId")
            else -> "$ID=? AND $ORIGINAL_ID=? AND $ORIGINAL_INSTANCE_TIME=? AND $LIVE_IN_CALENDAR" to
                arrayOf("${key.eventId}", "$masterId", "${key.originalStartMillis}", "$calendarId")
        }
        return resolver.update(Events.CONTENT_URI, values, selection, args) > 0
    }

    /** 제공자는 예외 회차 삽입에서 DTEND 등을 거절하고 끝을 원래 일정의 길이로 다시 계산하므로, 그 열은 만든 뒤 고친다. */
    private fun insertExceptionEvent(calendarId: Long, key: EventKey, toValues: (ProviderInstance) -> ContentValues): Boolean {
        val instance = reader.lookupInstance(calendarId, key.eventId, key.originalStartMillis) ?: return false
        val values = toValues(instance)
        val allowed = ContentValues(values).apply {
            keySet().retainAll(EXCEPTION_INSERT_COLUMNS)
            if (!containsKey(Events.STATUS)) put(Events.STATUS, instance.status)
            put(Events.ORIGINAL_INSTANCE_TIME, key.originalStartMillis)
        }
        val rest = ContentValues(values).apply { keySet().removeAll(EXCEPTION_INSERT_COLUMNS) }
        val exceptionUri = ContentUris.withAppendedId(Events.CONTENT_EXCEPTION_URI, key.eventId)
        val id = resolver.insert(exceptionUri, allowed)?.let(ContentUris::parseId) ?: return false
        return rest.size() == 0 || patchEvent(calendarId, EventKey(id, ProviderInstance.ORIGINAL_START_OF_NON_RECURRING_EVENT, null), rest)
    }

    private companion object {
        const val ID = Events._ID
        const val ORIGINAL_ID = Events.ORIGINAL_ID
        const val ORIGINAL_INSTANCE_TIME = Events.ORIGINAL_INSTANCE_TIME
        const val LIVE_IN_CALENDAR = "${Events.CALENDAR_ID}=? AND ${Events.DELETED}=0"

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

private val EventKey.isMasterOccurrence
    get() = originalEventId == null && originalStartMillis != ProviderInstance.ORIGINAL_START_OF_NON_RECURRING_EVENT

private fun ChangedEvent.toEventValues() = ContentValues().apply {
    startMillis?.let { put(Events.DTSTART, it) }
    endMillis?.let { put(Events.DTEND, it) }
    title?.let { put(Events.TITLE, it) }
    location?.let { put(Events.EVENT_LOCATION, it) }
    description?.let { put(Events.DESCRIPTION, it) }
}
