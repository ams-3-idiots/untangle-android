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

    fun observeChanges(): Flow<Unit> = callbackFlow {
        val observer = object : ContentObserver(null) {
            override fun onChange(selfChange: Boolean) {
                trySend(Unit)
            }
        }
        resolver.registerContentObserver(CalendarContract.CONTENT_URI, true, observer)
        awaitClose { resolver.unregisterContentObserver(observer) }
    }.conflate()

    private fun queryCalendars(): List<ProviderCalendar> =
        resolver.query(Calendars.CONTENT_URI, CalendarQuery.PROJECTION, null, null, null)
            ?.use { cursor -> cursor.buildList(CalendarQuery::toModel) }
            ?: error("캘린더 제공자가 응답하지 않습니다")

    private fun queryInstances(calendarId: Long, range: TimeRange): List<ProviderInstance> {
        val uri = Instances.CONTENT_URI.buildUpon()
            .also { ContentUris.appendId(it, range.startMillis) }
            .also { ContentUris.appendId(it, range.endMillisExclusive - 1) }
            .build()
        return resolver.query(
            uri,
            InstanceQuery.PROJECTION,
            InstanceQuery.SELECTION,
            arrayOf(calendarId.toString()),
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
}

private fun <T : Any> Cursor.buildList(toModel: (Cursor) -> T?): List<T> {
    val cursor = this
    return kotlin.collections.buildList { while (cursor.moveToNext()) toModel(cursor)?.let(::add) }
}

private fun Cursor.text(index: Int): String? = getStringOrNull(index)?.takeIf(String::isNotBlank)
