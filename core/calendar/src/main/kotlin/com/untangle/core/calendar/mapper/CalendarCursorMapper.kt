package com.untangle.core.calendar.mapper

import android.database.Cursor
import android.provider.CalendarContract
import android.provider.CalendarContract.Calendars
import android.provider.CalendarContract.Events
import android.provider.CalendarContract.Instances
import com.untangle.core.calendar.model.CalendarInstance
import com.untangle.core.calendar.model.CalendarInfo
import com.untangle.core.calendar.model.DeviceCalendarType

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

internal fun Cursor.toDeviceCalendarType(): DeviceCalendarType? {
    val accessLevel = int(Calendars.CALENDAR_ACCESS_LEVEL) ?: Calendars.CAL_ACCESS_NONE
    if (accessLevel < Calendars.CAL_ACCESS_READ || int(Calendars.DELETED) == 1) return null
    val accountType = text(Calendars.ACCOUNT_TYPE) ?: return null
    val isLocal = accountType == CalendarContract.ACCOUNT_TYPE_LOCAL
    return DeviceCalendarType(
        info = CalendarInfo(
            accountName = text(Calendars.ACCOUNT_NAME) ?: return null,
            accountType = accountType,
            calendarSyncId = when (accountType) {
                CalendarContract.ACCOUNT_TYPE_LOCAL -> null
                // Google 캘린더는 기기에서 _SYNC_ID가 비고 CAL_SYNC1에 값이 있다.
                ACCOUNT_TYPE_GOOGLE -> text(Calendars.CAL_SYNC1)
                else -> text(Calendars._SYNC_ID)
            },
            deviceCalendarId = long(Calendars._ID),
        ),
        displayName = text(Calendars.CALENDAR_DISPLAY_NAME),
        color = int(Calendars.CALENDAR_COLOR),
        isWritable = accessLevel >= Calendars.CAL_ACCESS_CONTRIBUTOR,
        isLocal = isLocal,
        isPrimary = int(Calendars.IS_PRIMARY) == 1,
    )
}

internal fun Cursor.toInstance(): CalendarInstance {
    val begin = long(Instances.BEGIN)
    val rrule = text(Instances.RRULE)
    val originalId = text(Instances.ORIGINAL_ID)?.toLongOrNull()
    val isRecurring = rrule != null || text(Instances.RDATE) != null || originalId != null
    return CalendarInstance(
        eventId = long(Instances.EVENT_ID),
        beginMillis = begin,
        endMillis = long(Instances.END),
        isAllDay = int(Instances.ALL_DAY) == 1,
        timeZone = text(Instances.EVENT_TIMEZONE),
        originalStartMillis = longOrNull(Instances.ORIGINAL_INSTANCE_TIME)
            ?: if (isRecurring) begin else CalendarInstance.ORIGINAL_START_OF_NON_RECURRING_EVENT,
        originalEventId = originalId,
        iCalUid = text(Instances.UID_2445),
        syncId = text(Events._SYNC_ID),
        originalSyncId = text(Instances.ORIGINAL_SYNC_ID),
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
private fun Cursor.text(column: String): String? =
    getString(getColumnIndexOrThrow(column))?.takeIf(String::isNotBlank)

private fun Cursor.int(column: String): Int? =
    getColumnIndexOrThrow(column).let { if (isNull(it)) null else getInt(it) }

private fun Cursor.long(column: String): Long = getLong(getColumnIndexOrThrow(column))

private fun Cursor.longOrNull(column: String): Long? =
    getColumnIndexOrThrow(column).let { if (isNull(it)) null else getLong(it) }
