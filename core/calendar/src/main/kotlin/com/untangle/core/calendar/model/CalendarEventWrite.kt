package com.untangle.core.calendar.model

import android.content.ContentValues

/** [ProviderInstance]의 ([ProviderInstance.eventId], [ProviderInstance.originalStartMillis])다. */
data class EventKey(
    val eventId: Long,
    val originalStartMillis: Long,
)

/** null인 항목은 그대로 둔다. 참석자·알림·반복 규칙은 고치지 않는다. */
data class EventChange(
    val startMillis: Long? = null,
    val endMillis: Long? = null,
    val title: String? = null,
    val location: String? = null,
    val description: String? = null,
)

enum class DeleteScope { OCCURRENCE, SERIES }

/** 지우기 전의 값이다. 부르는 쪽은 내용을 볼 수 없다. */
sealed interface DeletedEvent

internal class OccurrenceDeletion(
    val info: CalendarInfo,
    val exceptionId: Long,
    /** 이미 있던 예외 회차의 지우기 전 상태다. [created]이면 쓰지 않는다. */
    val status: Int?,
    /** 지울 때 새로 만든 예외 회차인지다. */
    val created: Boolean,
) : DeletedEvent

internal class WholeDeletion(
    val info: CalendarInfo,
    val event: EventSnapshot,
    val exceptions: List<EventSnapshot>,
) : DeletedEvent

internal class EventSnapshot(val values: ContentValues, val reminders: List<ContentValues>)
