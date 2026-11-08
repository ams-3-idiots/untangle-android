package com.untangle.core.calendar.mapper

import android.database.Cursor
import android.provider.CalendarContract
import android.provider.CalendarContract.Calendars
import android.provider.CalendarContract.Events
import android.provider.CalendarContract.Instances
import com.untangle.core.calendar.model.CalendarInstance
import com.untangle.core.calendar.model.CalendarInfo
import com.untangle.core.calendar.model.DeviceCalendarType
import com.untangle.core.calendar.model.IdentityKeyKind

private const val ACCOUNT_TYPE_GOOGLE = "com.google"

internal val CALENDAR_COLUMNS = arrayOf(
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

internal val INSTANCE_COLUMNS = arrayOf(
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

internal class CalendarRow(val id: Long, val calendar: DeviceCalendarType)

internal fun Cursor.toCalendarRow(): CalendarRow? {
    val accessLevel = int(Calendars.CALENDAR_ACCESS_LEVEL) ?: Calendars.CAL_ACCESS_NONE
    if (accessLevel < Calendars.CAL_ACCESS_READ || int(Calendars.DELETED) == 1) return null
    val accountType = text(Calendars.ACCOUNT_TYPE) ?: return null
    val id = long(Calendars._ID)
    val isLocal = accountType == CalendarContract.ACCOUNT_TYPE_LOCAL
    return CalendarRow(
        id = id,
        calendar = DeviceCalendarType(
            info = CalendarInfo(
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

/**
 * iCalUID가 없으면 서버 일정 식별값(`_SYNC_ID`), 그것도 없으면 기기 안 일정 번호를 키로 쓴다.
 * 예외 회차는 원래 반복 일정의 값을 써서 같은 반복의 회차가 한 키를 갖는다. 원래 일정의 iCalUID는
 * 일정 표를 한 번 더 읽어야 알 수 있어 부르는 쪽이 [IdentityKeyKind.FALLBACK]인 회차에 덮어쓴다.
 */
internal fun Cursor.toInstance(): CalendarInstance {
    val eventId = long(Instances.EVENT_ID)
    val begin = long(Instances.BEGIN)
    val uid = text(Instances.UID_2445)
    val rrule = text(Instances.RRULE)
    val originalId = text(Instances.ORIGINAL_ID)?.toLongOrNull()
    val syncId = text(Events._SYNC_ID)
    // 예외 회차의 자기 식별값은 원래 일정과 달라, 원래 일정의 식별값이 없으면 원래 일정 번호로 간다.
    val seriesKey = if (originalId != null) text(Instances.ORIGINAL_SYNC_ID) ?: originalId.toString() else syncId ?: eventId.toString()
    val isRecurring = rrule != null || text(Instances.RDATE) != null || originalId != null
    return CalendarInstance(
        eventId = eventId,
        beginMillis = begin,
        endMillis = long(Instances.END),
        isAllDay = int(Instances.ALL_DAY) == 1,
        timeZone = text(Instances.EVENT_TIMEZONE),
        identityKey = uid ?: seriesKey,
        identityKeyKind = if (uid != null) IdentityKeyKind.ICAL_UID else IdentityKeyKind.FALLBACK,
        originalStartMillis = longOrNull(Instances.ORIGINAL_INSTANCE_TIME) ?: begin.takeIf { isRecurring },
        originalEventId = originalId,
        syncId = syncId,
        title = text(Instances.TITLE),
        location = text(Instances.EVENT_LOCATION),
        description = text(Instances.DESCRIPTION),
        rrule = rrule,
    )
}

internal fun <T> Cursor.rows(row: Cursor.() -> T): List<T> = buildList {
    while (moveToNext()) add(row())
}

// Cursor는 열 번호로 읽고 getInt·getLong이 NULL을 0으로 돌려주므로, 열 이름으로 읽고 NULL을 null로 남긴다.
internal fun Cursor.text(column: String): String? =
    getString(getColumnIndexOrThrow(column))?.takeIf(String::isNotBlank)

private fun Cursor.int(column: String): Int? =
    getColumnIndexOrThrow(column).let { if (isNull(it)) null else getInt(it) }

internal fun Cursor.long(column: String): Long = getLong(getColumnIndexOrThrow(column))

private fun Cursor.longOrNull(column: String): Long? =
    getColumnIndexOrThrow(column).let { if (isNull(it)) null else getLong(it) }
