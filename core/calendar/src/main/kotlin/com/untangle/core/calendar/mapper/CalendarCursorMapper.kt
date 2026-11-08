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
import java.security.MessageDigest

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

/** 예외 회차의 iCalUID는 원래 일정을 한 번 더 읽어야 알 수 있어, 커서 행을 모아 둔 뒤 [toInstance]로 바꾼다. */
internal class InstanceRow(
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
    val originalSyncId: String?,
)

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

internal fun Cursor.toInstanceRow() = InstanceRow(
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
    originalSyncId = text(Instances.ORIGINAL_SYNC_ID),
)

internal fun InstanceRow.toInstance(info: CalendarInfo, parentUids: Map<Long, String>): CalendarInstance {
    val icalUid = uid ?: originalId?.let(parentUids::get)
    val isRecurring = rrule != null || rdate != null || originalId != null
    return CalendarInstance(
        eventId = eventId,
        beginMillis = begin,
        endMillis = end,
        isAllDay = isAllDay,
        timeZone = timeZone,
        identityKey = icalUid ?: fallbackKey(info),
        identityKeyKind = if (icalUid != null) IdentityKeyKind.ICAL_UID else IdentityKeyKind.FALLBACK,
        originalStartMillis = originalInstanceTime ?: begin.takeIf { isRecurring },
        originalEventId = originalId,
        syncId = syncId,
        title = title,
        location = location,
        description = description,
        rrule = rrule,
    )
}

/**
 * 서버가 준 일정 식별값(`_SYNC_ID`)이 있으면 다른 기기에서도 같은 키가 나오고, 없을 때만 기기 안 번호를 쓴다.
 * 예외 회차는 원래 반복 일정의 값을 써서 같은 반복의 회차가 한 키를 갖는다. 원래 일정의 식별값이 아직 없으면
 * 자기 식별값으로 갈라지지 않게 기기 안 번호로 간다.
 * 키는 서버와 AI로 나가므로 계정 이름이 보이지 않게 캘린더 부분을 해시한다.
 */
private fun InstanceRow.fallbackKey(info: CalendarInfo): String {
    val calendar = listOf(info.accountType, info.accountName, info.calendarSyncId ?: info.deviceCalendarId)
        .joinToString("\n")
    val hash = MessageDigest.getInstance("SHA-256").digest(calendar.toByteArray())
        .take(16).joinToString("") { "%02x".format(it) }
    val seriesSyncId = if (originalId != null) originalSyncId else syncId
    return seriesSyncId?.let { "sync-$hash-$it" } ?: "device-$hash-${originalId ?: eventId}"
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
