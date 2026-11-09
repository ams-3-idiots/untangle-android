package com.untangle.core.calendar

import android.content.ContentUris
import android.content.Context
import android.database.ContentObserver
import android.provider.CalendarContract
import android.provider.CalendarContract.Calendars
import android.provider.CalendarContract.Instances
import com.untangle.core.calendar.mapper.CALENDAR_COLUMNS
import com.untangle.core.calendar.mapper.INSTANCE_COLUMNS
import com.untangle.core.calendar.mapper.rows
import com.untangle.core.calendar.mapper.toDeviceCalendarType
import com.untangle.core.calendar.mapper.toInstance
import com.untangle.core.calendar.model.CalendarInstance
import com.untangle.core.calendar.model.CalendarInfo
import com.untangle.core.calendar.model.DeviceCalendarType
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.withContext

class DeviceCalendarDataSource @Inject constructor(
    @ApplicationContext private val context: Context,
) {

    suspend fun listCalendars(): List<DeviceCalendarType> = read { queryCalendars() }

    /** 목록에 들지 않거나 사라진 캘린더는 null이다. */
    suspend fun findCalendar(info: CalendarInfo): DeviceCalendarType? = read { findRow(info) }

    /**
     * 끝은 포함하지 않는다. 시작이 끝보다 앞서야 한다.
     * 캘린더가 사라지면 null이다. 빈 목록은 기간 안에 일정이 없다는 뜻이다.
     * 회차는 (eventId, originalStartMillis) 순으로 돌아온다.
     */
    suspend fun readInstances(
        info: CalendarInfo,
        startMillis: Long,
        endMillisExclusive: Long,
    ): List<CalendarInstance>? {
        require(startMillis < endMillisExclusive) { "기간의 시작이 끝보다 앞서야 합니다" }
        return read {
            val calendar = findRow(info) ?: return@read null
            queryInstances(calendar.info.deviceCalendarId, startMillis, endMillisExclusive)
        }
    }

    /** 제공자가 어느 캘린더가 바뀌었는지 알리지 않아, 다른 캘린더의 변경에도 신호가 나간다. */
    fun observeChanges(): Flow<Unit> = callbackFlow {
        val observer = object : ContentObserver(null) {
            override fun onChange(selfChange: Boolean) {
                trySend(Unit)
            }
        }
        context.contentResolver.registerContentObserver(CalendarContract.CONTENT_URI, true, observer)
        awaitClose { context.contentResolver.unregisterContentObserver(observer) }
    }.conflate()

    private suspend fun <T> read(block: () -> T): T = withContext(Dispatchers.IO) { block() }

    private fun findRow(info: CalendarInfo): DeviceCalendarType? {
        val isLocal = info.accountType == CalendarContract.ACCOUNT_TYPE_LOCAL
        if (!isLocal && info.calendarSyncId == null) return null
        return queryCalendars().firstOrNull {
            it.info.accountName == info.accountName &&
                it.info.accountType == info.accountType &&
                if (isLocal) it.info.deviceCalendarId == info.deviceCalendarId else it.info.calendarSyncId == info.calendarSyncId
        }
    }

    private fun queryCalendars(): List<DeviceCalendarType> =
        context.contentResolver.query(Calendars.CONTENT_URI, CALENDAR_COLUMNS, null, null, null)
            ?.use { cursor -> cursor.rows { toDeviceCalendarType() }.filterNotNull() }
            ?: error("캘린더 제공자가 응답하지 않습니다")

    private fun queryInstances(calendarId: Long, startMillis: Long, endMillisExclusive: Long): List<CalendarInstance> {
        // 제공자는 범위의 양 끝을 포함한다. 끝은 1을 빼서 넘기고, 시작 시각에 끝난 회차는 거른다.
        val uri = Instances.CONTENT_URI.buildUpon()
            .also { ContentUris.appendId(it, startMillis) }
            .also { ContentUris.appendId(it, endMillisExclusive - 1) }
            .build()
        return context.contentResolver.query(
            uri,
            INSTANCE_COLUMNS,
            "${Instances.CALENDAR_ID}=?",
            arrayOf(calendarId.toString()),
            INSTANCE_KEY_ORDER,
        )?.use { cursor -> cursor.rows { toInstance() } }
            ?.filter { it.endMillis > startMillis || it.beginMillis == startMillis }
            ?: error("캘린더 제공자가 응답하지 않습니다")
    }

    private companion object {
        // 한 일정 번호에 회차가 여럿인 것은 아직 고치지 않은 반복 일정뿐이고, 그 회차의 원래 시작 시각이 BEGIN이다.
        // 그래서 이 순서가 (eventId, originalStartMillis) 순서와 같다.
        const val INSTANCE_KEY_ORDER = "${Instances.EVENT_ID}, ${Instances.BEGIN}"
    }
}
