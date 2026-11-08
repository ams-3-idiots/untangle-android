package com.untangle.core.database.model

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index

/** 사본 올리기가 이 값으로 `iCalUid`와 `fallbackKey`를 가른다. */
enum class EventIdentityKeyKind {
    ICAL_UID,
    FALLBACK,
}

/**
 * 연결한 캘린더의 회차 한 건. 시각은 UTC 밀리초뿐이다: 종일 일정은 UTC로, 나머지는 기기 시간대로 계산하며 `time_zone`은 쓰지 않는다.
 * 제목·장소·메모는 로그와 분석 이벤트에 싣지 않는다.
 */
@Entity(
    tableName = "event",
    primaryKeys = ["event_id", "begin_millis"],
    indices = [Index(value = ["begin_millis", "end_millis"])],
)
data class EventEntity(
    @ColumnInfo(name = "event_id")
    val eventId: Long,
    @ColumnInfo(name = "begin_millis")
    val beginMillis: Long,
    @ColumnInfo(name = "end_millis")
    val endMillis: Long,
    @ColumnInfo(name = "is_all_day")
    val isAllDay: Boolean,
    @ColumnInfo(name = "time_zone")
    val timeZone: String?,
    @ColumnInfo(name = "identity_key")
    val identityKey: String,
    @ColumnInfo(name = "identity_key_kind")
    val identityKeyKind: EventIdentityKeyKind,
    @ColumnInfo(name = "original_start_millis")
    val originalStartMillis: Long?,
    /** 예외 회차가 속한 원래 반복 일정의 `_ID`. 예외 회차가 아니면 null이고, 기기 안에서만 통하므로 서버로 보내지 않는다. */
    @ColumnInfo(name = "original_event_id")
    val originalEventId: Long?,
    @ColumnInfo(name = "sync_id")
    val syncId: String?,
    val title: String?,
    val location: String?,
    val description: String?,
    val rrule: String?,
) {
    // 회차 하나만 옮긴 예외 회차는 rrule이 비어 있어 original_start_millis로도 판별한다.
    val isRecurring: Boolean
        get() = !rrule.isNullOrEmpty() || originalStartMillis != null
}

/**
 * 한 행(`id` = 0)뿐이다. 행이 없거나 식별이 지금 연결한 캘린더와 다르면 맞춘 적이 없는 것이고, 사본 올리기는 빈 표를 올리지 않는다.
 */
@Entity(tableName = "event_sync_state", primaryKeys = ["id"])
data class EventSyncStateEntity(
    val id: Int = 0,
    @ColumnInfo(name = "account_name")
    val accountName: String,
    @ColumnInfo(name = "account_type")
    val accountType: String,
    /** 캘린더 표의 `_ID`. 기기 안에서만 통하므로 서버로 보내지 않는다. `calendar_sync_id`가 없는 로컬 캘린더는 이 값으로 가른다. */
    @ColumnInfo(name = "calendar_id")
    val calendarId: Long,
    /** Google이면 `CAL_SYNC1`, 그 밖의 동기화 계정이면 캘린더 `_SYNC_ID`, 로컬 캘린더면 null이다. */
    @ColumnInfo(name = "calendar_sync_id")
    val calendarSyncId: String?,
    @ColumnInfo(name = "range_start_millis")
    val rangeStartMillis: Long,
    /** 포함하지 않는다. */
    @ColumnInfo(name = "range_end_millis")
    val rangeEndMillis: Long,
    @ColumnInfo(name = "range_time_zone")
    val rangeTimeZone: String,
    @ColumnInfo(name = "calendar_color")
    val calendarColor: Int?,
)

/** 맞춘 상태와 그 기간의 회차를 한 시점에 읽은 값. */
data class EventSyncSnapshot(
    val state: EventSyncStateEntity,
    val events: List<EventEntity>,
)
