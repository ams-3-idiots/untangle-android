package com.untangle.core.calendar

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.database.Cursor
import android.provider.CalendarContract
import android.provider.CalendarContract.Calendars
import android.provider.CalendarContract.Events
import android.provider.CalendarContract.Instances
import dagger.hilt.android.qualifiers.ApplicationContext
import java.security.MessageDigest
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.withContext

internal class AndroidDeviceCalendarDataSource @Inject constructor(
    @ApplicationContext private val context: Context,
) : DeviceCalendarDataSource {

    override suspend fun listCalendars(): CalendarResult<List<DeviceCalendar>> = read {
        queryCalendars()?.let { rows -> CalendarResult.Success(rows.map { it.calendar }) }
            ?: CalendarResult.CalendarNotFound
    }

    override suspend fun findCalendar(ref: CalendarRef): CalendarResult<DeviceCalendar> = read {
        findRow(ref)?.let { CalendarResult.Success(it.calendar) } ?: CalendarResult.CalendarNotFound
    }

    override suspend fun readInstances(
        ref: CalendarRef,
        startMillis: Long,
        endMillisExclusive: Long,
    ): CalendarResult<List<CalendarInstance>> {
        require(startMillis < endMillisExclusive) { "기간의 시작이 끝보다 앞서야 합니다" }
        return read {
            val calendar = findRow(ref) ?: return@read CalendarResult.CalendarNotFound
            // null을 빈 목록으로 돌려주면 부르는 쪽이 기간 안의 일정이 모두 지워졌다고 본다.
            val rows = queryInstances(calendar.id, startMillis, endMillisExclusive)
                ?: return@read CalendarResult.CalendarNotFound
            val parentUids = queryParentUids(rows)
            CalendarResult.Success(rows.map { it.toInstance(ref, parentUids) })
        }
    }

    override fun observeChanges(): Flow<CalendarChange> = callbackFlow {
        if (!hasReadPermission()) {
            trySend(CalendarChange.PermissionDenied)
            close()
            return@callbackFlow
        }
        val observer = object : ContentObserver(null) {
            override fun onChange(selfChange: Boolean) {
                trySend(CalendarChange.Changed)
            }
        }
        try {
            context.contentResolver.registerContentObserver(CalendarContract.CONTENT_URI, true, observer)
        } catch (_: SecurityException) {
            trySend(CalendarChange.PermissionDenied)
            close()
            return@callbackFlow
        }
        awaitClose { context.contentResolver.unregisterContentObserver(observer) }
    }.conflate()

    private suspend fun <T> read(block: () -> CalendarResult<T>): CalendarResult<T> =
        withContext(Dispatchers.IO) {
            if (!hasReadPermission()) return@withContext CalendarResult.PermissionDenied
            try {
                block()
            } catch (_: SecurityException) {
                CalendarResult.PermissionDenied
            }
        }

    private fun hasReadPermission(): Boolean =
        context.checkSelfPermission(Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED

    private fun findRow(ref: CalendarRef): CalendarRow? {
        if (ref.calendarSyncId == null && ref.deviceCalendarId == null) return null
        return queryCalendars()?.firstOrNull { it.calendar.ref == ref }
    }

    private fun queryCalendars(): List<CalendarRow>? =
        context.contentResolver.query(Calendars.CONTENT_URI, CALENDAR_COLUMNS, null, null, null)
            ?.use { cursor -> cursor.rows { calendarRow() }.filterNotNull() }

    private fun queryInstances(calendarId: Long, startMillis: Long, endMillisExclusive: Long): List<InstanceRow>? {
        // 제공자는 범위의 끝을 포함해 돌려준다.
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
        )?.use { cursor -> cursor.rows { instanceRow() } }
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

    private class CalendarRow(val id: Long, val calendar: DeviceCalendar)

    private class InstanceRow(
        val eventId: Long,
        val begin: Long,
        val end: Long,
        val isAllDay: Boolean,
        val timeZone: String?,
        val title: String?,
        val location: String?,
        val description: String?,
        val rrule: String?,
        val rdate: String?,
        val originalId: Long?,
        val originalInstanceTime: Long?,
        val uid: String?,
        val syncId: String?,
    )

    private fun InstanceRow.toInstance(ref: CalendarRef, parentUids: Map<Long, String>): CalendarInstance {
        val icalUid = uid ?: originalId?.let(parentUids::get)
        val isRecurring = rrule != null || rdate != null || originalId != null
        return CalendarInstance(
            eventId = eventId,
            beginMillis = begin,
            endMillis = end,
            isAllDay = isAllDay,
            timeZone = timeZone,
            identityKey = icalUid ?: fallbackKey(ref, originalId ?: eventId),
            identityKeyKind = if (icalUid != null) IdentityKeyKind.ICAL_UID else IdentityKeyKind.FALLBACK,
            originalStartMillis = originalInstanceTime ?: begin.takeIf { isRecurring },
            syncId = syncId,
            title = title,
            location = location,
            description = description,
            rrule = rrule,
        )
    }

    private fun Cursor.calendarRow(): CalendarRow? {
        val accessLevel = int(Calendars.CALENDAR_ACCESS_LEVEL) ?: Calendars.CAL_ACCESS_NONE
        if (accessLevel < Calendars.CAL_ACCESS_READ || int(Calendars.DELETED) == 1) return null
        val accountType = text(Calendars.ACCOUNT_TYPE) ?: return null
        val id = long(Calendars._ID)
        val isLocal = accountType == CalendarContract.ACCOUNT_TYPE_LOCAL
        return CalendarRow(
            id = id,
            calendar = DeviceCalendar(
                ref = CalendarRef(
                    accountName = text(Calendars.ACCOUNT_NAME) ?: return null,
                    accountType = accountType,
                    calendarSyncId = when (accountType) {
                        CalendarContract.ACCOUNT_TYPE_LOCAL -> null
                        // Google 캘린더는 기기에서 _SYNC_ID가 비고 CAL_SYNC1에 값이 있다.
                        ACCOUNT_TYPE_GOOGLE -> text(Calendars.CAL_SYNC1)
                        else -> text(Calendars._SYNC_ID)
                    },
                    deviceCalendarId = id.takeIf { isLocal },
                ),
                displayName = text(Calendars.CALENDAR_DISPLAY_NAME),
                color = int(Calendars.CALENDAR_COLOR),
                isWritable = accessLevel >= Calendars.CAL_ACCESS_CONTRIBUTOR,
                isLocal = isLocal,
                isPrimary = int(Calendars.IS_PRIMARY) == 1,
            ),
        )
    }

    private fun Cursor.instanceRow() = InstanceRow(
        eventId = long(Instances.EVENT_ID),
        begin = long(Instances.BEGIN),
        end = long(Instances.END),
        isAllDay = int(Instances.ALL_DAY) == 1,
        timeZone = text(Instances.EVENT_TIMEZONE),
        title = text(Instances.TITLE),
        location = text(Instances.EVENT_LOCATION),
        description = text(Instances.DESCRIPTION),
        rrule = text(Instances.RRULE),
        rdate = text(Instances.RDATE),
        originalId = text(Instances.ORIGINAL_ID)?.toLongOrNull(),
        originalInstanceTime = longOrNull(Instances.ORIGINAL_INSTANCE_TIME),
        uid = text(Instances.UID_2445),
        syncId = text(Events._SYNC_ID),
    )

    private companion object {
        const val ACCOUNT_TYPE_GOOGLE = "com.google"
        const val MAX_QUERY_ARGS = 500

        val CALENDAR_COLUMNS = arrayOf(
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

        val INSTANCE_COLUMNS = arrayOf(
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
        )

        /** 대체 키는 서버와 AI로 나가므로 계정 이름이 그대로 보이지 않게 캘린더 부분을 해시한다. */
        fun fallbackKey(ref: CalendarRef, eventId: Long): String {
            val calendar = listOf(ref.accountType, ref.accountName, ref.calendarSyncId ?: ref.deviceCalendarId)
                .joinToString("\n")
            val hash = MessageDigest.getInstance("SHA-256").digest(calendar.toByteArray())
                .take(16).joinToString("") { "%02x".format(it) }
            return "device-$hash-$eventId"
        }

        fun <T> Cursor.rows(row: Cursor.() -> T): List<T> = buildList {
            while (moveToNext()) add(row())
        }

        fun Cursor.text(column: String): String? =
            getString(getColumnIndexOrThrow(column))?.takeIf(String::isNotBlank)

        fun Cursor.int(column: String): Int? =
            getColumnIndexOrThrow(column).let { if (isNull(it)) null else getInt(it) }

        fun Cursor.long(column: String): Long = getLong(getColumnIndexOrThrow(column))

        fun Cursor.longOrNull(column: String): Long? =
            getColumnIndexOrThrow(column).let { if (isNull(it)) null else getLong(it) }
    }
}
