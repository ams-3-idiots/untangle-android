package com.untangle.core.calendar

import android.content.ContentUris
import android.content.Context
import android.database.ContentObserver
import android.database.Cursor
import android.provider.CalendarContract
import android.provider.CalendarContract.Calendars
import android.provider.CalendarContract.Events
import android.provider.CalendarContract.Instances
import androidx.core.database.getIntOrNull
import androidx.core.database.getLongOrNull
import androidx.core.database.getStringOrNull
import com.untangle.core.calendar.model.CalendarInfo
import com.untangle.core.calendar.model.ProviderCalendar
import com.untangle.core.calendar.model.ProviderInstance
import com.untangle.core.calendar.model.TimeRange
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.withContext

class CalendarProviderReader @Inject constructor(
    @ApplicationContext context: Context,
) {
    private val resolver = context.contentResolver

    suspend fun loadCalendars(): List<ProviderCalendar> = withContext(Dispatchers.IO) { queryCalendars() }

    /** 목록에 들지 않거나 사라진 캘린더는 null이다. */
    suspend fun lookupCalendar(info: CalendarInfo): ProviderCalendar? = withContext(Dispatchers.IO) { findRow(info) }

    /**
     * 캘린더가 사라지면 null이다. 빈 목록은 기간 안에 일정이 없다는 뜻이다.
     * 회차는 (eventId, originalStartMillis) 순으로 돌아온다.
     */
    suspend fun loadInstances(info: CalendarInfo, range: TimeRange): List<ProviderInstance>? =
        withContext(Dispatchers.IO) {
            val selectedCalendar = findRow(info) ?: return@withContext null
            queryInstances(selectedCalendar.info.deviceCalendarId, range)
        }

    /** 제공자가 어느 캘린더가 바뀌었는지 알리지 않아, 다른 캘린더의 변경에도 신호가 나간다. */
    fun observeChanges(): Flow<Unit> = callbackFlow {
        val observer = object : ContentObserver(null) {
            override fun onChange(selfChange: Boolean) {
                trySend(Unit)
            }
        }
        resolver.registerContentObserver(CalendarContract.CONTENT_URI, true, observer)
        awaitClose { resolver.unregisterContentObserver(observer) }
    }.conflate()

    private fun findRow(info: CalendarInfo): ProviderCalendar? {
        val isLocal = info.accountType == CalendarContract.ACCOUNT_TYPE_LOCAL
        if (!isLocal && info.calendarSyncId == null) return null
        return queryCalendars().firstOrNull {
            it.info.accountName == info.accountName &&
                it.info.accountType == info.accountType &&
                if (isLocal) it.info.deviceCalendarId == info.deviceCalendarId else it.info.calendarSyncId == info.calendarSyncId
        }
    }

    private fun queryCalendars(): List<ProviderCalendar> =
        resolver.query(Calendars.CONTENT_URI, CalendarQuery.PROJECTION, null, null, null)
            ?.use { cursor -> cursor.rows { readCalendar() }.filterNotNull() }
            ?: error("캘린더 제공자가 응답하지 않습니다")

    private fun queryInstances(calendarId: Long, range: TimeRange): List<ProviderInstance> {
        // 제공자는 범위의 양 끝을 포함한다. 끝은 1을 빼서 넘기고, 시작 시각에 끝난 회차는 거른다.
        val uri = Instances.CONTENT_URI.buildUpon()
            .also { ContentUris.appendId(it, range.startMillis) }
            .also { ContentUris.appendId(it, range.endMillisExclusive - 1) }
            .build()
        return resolver.query(
            uri,
            InstanceQuery.PROJECTION,
            "${Instances.CALENDAR_ID}=?",
            arrayOf(calendarId.toString()),
            InstanceQuery.SORT_ORDER,
        )?.use { cursor -> cursor.rows { readInstance() } }
            ?.filter { it.endMillis > range.startMillis || it.beginMillis == range.startMillis }
            ?: error("캘린더 제공자가 응답하지 않습니다")
    }

    private fun Cursor.readCalendar(): ProviderCalendar? {
        val accessLevel = getIntOrNull(CalendarQuery.ACCESS_LEVEL) ?: Calendars.CAL_ACCESS_NONE
        if (accessLevel < Calendars.CAL_ACCESS_READ || getIntOrNull(CalendarQuery.DELETED) == 1) return null
        val accountType = text(CalendarQuery.ACCOUNT_TYPE) ?: return null
        return ProviderCalendar(
            info = CalendarInfo(
                accountName = text(CalendarQuery.ACCOUNT_NAME) ?: return null,
                accountType = accountType,
                calendarSyncId = when (accountType) {
                    CalendarContract.ACCOUNT_TYPE_LOCAL -> null
                    // Google 캘린더는 기기에서 _SYNC_ID가 비고 CAL_SYNC1에 값이 있다.
                    ACCOUNT_TYPE_GOOGLE -> text(CalendarQuery.CAL_SYNC1)
                    else -> text(CalendarQuery.SYNC_ID)
                },
                deviceCalendarId = getLong(CalendarQuery.ID),
            ),
            displayName = text(CalendarQuery.DISPLAY_NAME),
            color = getIntOrNull(CalendarQuery.COLOR),
            isWritable = accessLevel >= Calendars.CAL_ACCESS_CONTRIBUTOR,
            isLocal = accountType == CalendarContract.ACCOUNT_TYPE_LOCAL,
            isPrimary = getIntOrNull(CalendarQuery.IS_PRIMARY) == 1,
        )
    }

    private fun Cursor.readInstance(): ProviderInstance {
        val begin = getLong(InstanceQuery.BEGIN)
        val rrule = text(InstanceQuery.RRULE)
        val originalId = getLongOrNull(InstanceQuery.ORIGINAL_ID)
        val isRecurring = rrule != null || text(InstanceQuery.RDATE) != null || originalId != null
        return ProviderInstance(
            eventId = getLong(InstanceQuery.EVENT_ID),
            beginMillis = begin,
            endMillis = getLong(InstanceQuery.END),
            isAllDay = getIntOrNull(InstanceQuery.ALL_DAY) == 1,
            timeZone = text(InstanceQuery.TIME_ZONE),
            originalStartMillis = getLongOrNull(InstanceQuery.ORIGINAL_INSTANCE_TIME)
                ?: if (isRecurring) begin else ProviderInstance.ORIGINAL_START_OF_NON_RECURRING_EVENT,
            originalEventId = originalId,
            iCalUid = text(InstanceQuery.UID),
            syncId = text(InstanceQuery.SYNC_ID),
            originalSyncId = text(InstanceQuery.ORIGINAL_SYNC_ID),
            title = text(InstanceQuery.TITLE),
            location = text(InstanceQuery.LOCATION),
            description = text(InstanceQuery.DESCRIPTION),
            rrule = rrule,
        )
    }

    private fun <T> Cursor.rows(row: Cursor.() -> T): List<T> = buildList { while (moveToNext()) add(row()) }

    // 제공자가 빈 문자열로 둔 칸도 값이 없는 것으로 본다.
    private fun Cursor.text(index: Int): String? = getStringOrNull(index)?.takeIf(String::isNotBlank)

    /** 순번은 [PROJECTION]의 열 순서다. 열을 더하거나 옮기면 순번도 함께 고친다. */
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
    }

    /** 순번은 [PROJECTION]의 열 순서다. 열을 더하거나 옮기면 순번도 함께 고친다. */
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
            // _SYNC_ID는 SyncColumns에 있어 Instances에 상수가 없다.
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

        // 한 일정 번호에 회차가 여럿인 것은 아직 고치지 않은 반복 일정뿐이고, 그 회차의 원래 시작 시각이 BEGIN이다.
        // 그래서 이 순서가 (eventId, originalStartMillis) 순서와 같다.
        const val SORT_ORDER = "${Instances.EVENT_ID}, ${Instances.BEGIN}"
    }

    private companion object {
        const val ACCOUNT_TYPE_GOOGLE = "com.google"
    }
}
