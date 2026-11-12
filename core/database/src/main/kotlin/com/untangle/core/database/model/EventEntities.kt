package com.untangle.core.database.model

import androidx.room.ColumnInfo
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.Index

/**
 * 연결한 캘린더의 회차 한 건. 시각은 UTC 밀리초뿐이다: 종일 일정은 UTC로, 나머지는 기기 시간대로 계산하며 `time_zone`은 쓰지 않는다.
 * 제목·장소·메모는 로그와 분석 이벤트에 싣지 않는다.
 * 기본 키는 사본 맞추기가 짝짓는 키와 같아, 바뀐 회차는 지우고 넣지 않고 같은 키의 행을 바꾼다.
 */
@Entity(
    tableName = "event",
    primaryKeys = ["event_id", "original_start_millis"],
    indices = [Index(value = ["begin_millis", "end_millis"])],
)
data class EventEntity(
    @ColumnInfo(name = "event_id")
    val eventId: Long,
    /** 캘린더 표의 `_ID`. 회차가 어느 캘린더의 것인지 담아 읽는 쪽이 연결한 캘린더의 행만 보게 하며, 기기 안에서만 통하므로 서버로 보내지 않는다. */
    @ColumnInfo(name = "calendar_id")
    val calendarId: Long,
    /** 예외 회차는 `ORIGINAL_INSTANCE_TIME`, 반복 일정의 회차는 `BEGIN`, 반복이 아닌 일정은 [ORIGINAL_START_OF_NON_RECURRING_EVENT]다. */
    @ColumnInfo(name = "original_start_millis")
    val originalStartMillis: Long,
    @ColumnInfo(name = "begin_millis")
    val beginMillis: Long,
    @ColumnInfo(name = "end_millis")
    val endMillis: Long,
    @ColumnInfo(name = "is_all_day")
    val isAllDay: Boolean,
    @ColumnInfo(name = "time_zone")
    val timeZone: String?,
    /** 예외 회차가 속한 원래 반복 일정의 `_ID`. 예외 회차가 아니면 null이고, 기기 안에서만 통하므로 서버로 보내지 않는다. */
    @ColumnInfo(name = "original_event_id")
    val originalEventId: Long?,
    /** `UID_2445`. 가공하지 않고 싣기만 하며, Google 일정은 기기에서 비어 있다. */
    @ColumnInfo(name = "ical_uid")
    val iCalUid: String?,
    @ColumnInfo(name = "sync_id")
    val syncId: String?,
    /** 예외 회차가 속한 원래 반복 일정의 `_SYNC_ID`. */
    @ColumnInfo(name = "original_sync_id")
    val originalSyncId: String?,
    val title: String?,
    val location: String?,
    val description: String?,
    val rrule: String?,
    /** 사본 맞추기가 만든 행 해시. Kotlin `hashCode`처럼 실행마다 달라질 수 있는 값을 쓰지 않는다. */
    @ColumnInfo(name = "content_hash")
    val contentHash: Long,
    /**
     * 연동을 끌 때 "오늘 이후 일정 제거"로 남긴 지난 회차다. 맞추기는 이 행을 지우지 않고, 같은 키를 다시 읽으면 새 행으로 바꾼다.
     * 계획 탭은 그리기만 하고 누를 수 없게 한다. 지우는 것은 세션 폐기뿐이다.
     */
    @ColumnInfo(name = "is_retained", defaultValue = "0")
    val isRetained: Boolean = false,
    /** 남긴 행을 그릴 캘린더 색. 끈 뒤에는 `event_sync_state`가 없어 색을 행에 옮겨 둔다. */
    @ColumnInfo(name = "retained_color")
    val retainedColor: Int? = null,
) {
    val key: EventKey
        get() = EventKey(eventId, originalStartMillis)

    // 회차 하나만 옮긴 예외 회차는 rrule이 비어 있어 original_event_id로도 판별한다.
    val isRecurring: Boolean
        get() = !rrule.isNullOrEmpty() || originalEventId != null

    companion object {
        const val ORIGINAL_START_OF_NON_RECURRING_EVENT = 0L
    }
}

data class EventKey(
    @ColumnInfo(name = "event_id")
    val eventId: Long,
    @ColumnInfo(name = "original_start_millis")
    val originalStartMillis: Long,
)

data class EventKeyAndContentHash(
    @Embedded
    val key: EventKey,
    @ColumnInfo(name = "content_hash")
    val contentHash: Long,
)

/**
 * 한 행(`id` = [SINGLE_ROW_ID])뿐이다. 행이 없으면 맞춘 적이 없는 것이고, 사본 올리기는 빈 표를 올리지 않는다.
 * 어느 캘린더를 맞췄는지는 담지 않는다: 연결한 캘린더는 `calendar_link`가 정하고, 캘린더가 바뀌면 맞추기의 짝짓기가 옛 캘린더 행을 지운다.
 */
@Entity(tableName = "event_sync_state", primaryKeys = ["id"])
data class EventSyncStateEntity(
    val id: Int = SINGLE_ROW_ID,
    @ColumnInfo(name = "range_start_millis")
    val rangeStartMillis: Long,
    /** 포함하지 않는다. */
    @ColumnInfo(name = "range_end_millis")
    val rangeEndMillis: Long,
    @ColumnInfo(name = "range_time_zone")
    val rangeTimeZone: String,
    @ColumnInfo(name = "calendar_color")
    val calendarColor: Int?,
    /** 이 기간의 행 해시를 키 순서로 이어 만든 값. 기간이 다른 값과는 비교하지 않는다. */
    @ColumnInfo(name = "full_hash")
    val fullHash: Long,
) {
    fun hasSameRange(startMillis: Long, endMillis: Long): Boolean =
        rangeStartMillis == startMillis && rangeEndMillis == endMillis

    companion object {
        const val SINGLE_ROW_ID = 0
    }
}

/** 행이 없으면 연결하지 않았거나 연동을 끈 것이다. */
@Entity(tableName = "calendar_link", primaryKeys = ["id"])
data class CalendarLinkEntity(
    val id: Int = SINGLE_ROW_ID,
    @ColumnInfo(name = "account_name")
    val accountName: String,
    @ColumnInfo(name = "account_type")
    val accountType: String,
    @ColumnInfo(name = "calendar_id")
    val calendarId: Long,
    @ColumnInfo(name = "calendar_sync_id")
    val calendarSyncId: String?,
    @ColumnInfo(name = "is_writable")
    val isWritable: Boolean,
) {
    companion object {
        const val SINGLE_ROW_ID = 0
    }
}

/** 맞춘 상태와 그 기간의 회차를 한 시점에 읽은 값. 회차는 키 순서다. */
data class EventSyncSnapshot(
    val state: EventSyncStateEntity,
    val events: List<EventEntity>,
)
