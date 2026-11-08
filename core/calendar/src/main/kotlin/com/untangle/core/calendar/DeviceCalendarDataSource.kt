package com.untangle.core.calendar

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.provider.CalendarContract
import android.provider.CalendarContract.Calendars
import android.provider.CalendarContract.Events
import android.provider.CalendarContract.Instances
import com.untangle.core.calendar.mapper.CALENDAR_COLUMNS
import com.untangle.core.calendar.mapper.CalendarRow
import com.untangle.core.calendar.mapper.INSTANCE_COLUMNS
import com.untangle.core.calendar.mapper.InstanceRow
import com.untangle.core.calendar.mapper.long
import com.untangle.core.calendar.mapper.rows
import com.untangle.core.calendar.mapper.text
import com.untangle.core.calendar.mapper.toCalendarRow
import com.untangle.core.calendar.mapper.toInstance
import com.untangle.core.calendar.mapper.toInstanceRow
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

/** 권한이 없으면 모든 읽기와 관찰이 [SecurityException]을 던진다. */
class DeviceCalendarDataSource @Inject constructor(
    @ApplicationContext private val context: Context,
) {

    suspend fun listCalendars(): List<DeviceCalendarType> = read { queryCalendars().map { it.calendar } }

    /** 목록에 들지 않거나 사라진 캘린더는 null이다. */
    suspend fun findCalendar(info: CalendarInfo): DeviceCalendarType? = read { findRow(info)?.calendar }

    /**
     * 끝은 포함하지 않는다. 시작이 끝보다 앞서야 한다.
     * 캘린더가 사라지면 null이다. 빈 목록은 기간 안에 일정이 없다는 뜻이다.
     */
    suspend fun readInstances(
        info: CalendarInfo,
        startMillis: Long,
        endMillisExclusive: Long,
    ): List<CalendarInstance>? {
        require(startMillis < endMillisExclusive) { "기간의 시작이 끝보다 앞서야 합니다" }
        return read {
            val calendar = findRow(info) ?: return@read null
            val rows = queryInstances(calendar.id, startMillis, endMillisExclusive)
            val parentUids = queryParentUids(rows)
            rows.map { it.toInstance(info, parentUids) }
        }
    }

    /** 제공자가 어느 캘린더가 바뀌었는지 알리지 않아, 다른 캘린더의 변경에도 신호가 나간다. */
    fun observeChanges(): Flow<Unit> = callbackFlow {
        requireReadPermission()
        val observer = object : ContentObserver(null) {
            override fun onChange(selfChange: Boolean) {
                trySend(Unit)
            }
        }
        context.contentResolver.registerContentObserver(CalendarContract.CONTENT_URI, true, observer)
        awaitClose { context.contentResolver.unregisterContentObserver(observer) }
    }.conflate()

    private suspend fun <T> read(block: () -> T): T = withContext(Dispatchers.IO) {
        requireReadPermission()
        block()
    }

    private fun requireReadPermission() {
        if (context.checkSelfPermission(Manifest.permission.READ_CALENDAR) != PackageManager.PERMISSION_GRANTED) {
            throw SecurityException("READ_CALENDAR 권한이 없습니다")
        }
    }

    private fun findRow(info: CalendarInfo): CalendarRow? {
        if (info.calendarSyncId == null && info.deviceCalendarId == null) return null
        return queryCalendars().firstOrNull { it.calendar.info == info }
    }

    private fun queryCalendars(): List<CalendarRow> =
        context.contentResolver.query(Calendars.CONTENT_URI, CALENDAR_COLUMNS, null, null, null)
            ?.use { cursor -> cursor.rows { toCalendarRow() }.filterNotNull() }
            ?: error("캘린더 제공자가 응답하지 않습니다")

    private fun queryInstances(calendarId: Long, startMillis: Long, endMillisExclusive: Long): List<InstanceRow> {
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
            "${Instances.BEGIN}, ${Instances.EVENT_ID}",
        )?.use { cursor -> cursor.rows { toInstanceRow() } }
            ?.filter { it.end > startMillis || it.begin == startMillis }
            ?: error("캘린더 제공자가 응답하지 않습니다")
    }

    /** 예외 회차의 원래 일정은 회차가 기간 밖에 있을 수 있어 일정 표에서 읽는다. */
    private fun queryParentUids(rows: List<InstanceRow>): Map<Long, String> {
        val parentIds = rows.filter { it.uid == null }.mapNotNull { it.originalId }.distinct()
        return parentIds.chunked(MAX_QUERY_ARGS).flatMap { ids -> queryUids(ids) }.toMap()
    }

    private fun queryUids(ids: List<Long>): List<Pair<Long, String>> =
        context.contentResolver.query(
            Events.CONTENT_URI,
            arrayOf(Events._ID, Events.UID_2445),
            "${Events._ID} IN (${ids.joinToString(",") { "?" }})",
            ids.map(Long::toString).toTypedArray(),
            null,
        )?.use { cursor ->
            cursor.rows { text(Events.UID_2445)?.let { uid -> long(Events._ID) to uid } }.filterNotNull()
        }.orEmpty()

    private companion object {
        const val MAX_QUERY_ARGS = 500
    }
}
