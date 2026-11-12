package com.untangle.feature.chat.domain.model

/** 연결한 캘린더의 일정 하나를 고치거나 지우는 AI 변경안. [changes]는 고치기에서만 있고 바꾸는 항목만 null이 아니다. */
internal data class EventProposal(
    val id: String,
    val type: EventProposalType,
    val target: EventRef,
    val seen: EventValues,
    val changes: EventValues,
)

internal enum class EventProposalType(val wire: String) {
    UPDATE_EVENT("update_event"),
    DELETE_EVENT("delete_event"),
}

/** 기기 안 일정 번호와 회차 원래 시작 시각(반복이 아니면 0)이다. 서버 사본의 `eventId`·`originalStart`와 같은 값이다. */
internal data class EventRef(val eventId: Long, val originalStartMillis: Long)

/** [originalEventId]는 예외 회차의 원래 반복 일정 번호다. */
internal data class DeviceEvent(val ref: EventRef, val originalEventId: Long?, val values: EventValues)

internal data class EventValues(
    val startMillis: Long? = null,
    val endMillis: Long? = null,
    val title: String? = null,
    val location: String? = null,
    val description: String? = null,
)

internal enum class EventField { TIME, TITLE, LOCATION, DESCRIPTION }

/** 빈 글과 null은 같은 값이다. */
internal fun EventValues.differingFields(other: EventValues): List<EventField> = buildList {
    if (startMillis != other.startMillis || endMillis != other.endMillis) add(EventField.TIME)
    if (title.orEmpty() != other.title.orEmpty()) add(EventField.TITLE)
    if (location.orEmpty() != other.location.orEmpty()) add(EventField.LOCATION)
    if (description.orEmpty() != other.description.orEmpty()) add(EventField.DESCRIPTION)
}

internal sealed interface EventApplyResult {
    /** [written]은 쓴 회차다: 반복 회차를 처음 고치면 새 예외 회차의 번호다. */
    data class Applied(val written: EventRef) : EventApplyResult

    /** 기기의 지금 값이 AI가 본 값과 다르다. 쓰지 않았다. */
    data class NeedsConfirm(val current: EventValues) : EventApplyResult

    /** 연결한 캘린더가 읽기 전용이다. 쓰지 않았다. */
    data object ReadOnly : EventApplyResult
}

/** 쓰지 않았다. 권한 없음은 제공자가 던진 `SecurityException` 그대로 온다. */
internal class EventApplyException(val reason: Reason) : IllegalStateException(reason.name) {
    enum class Reason { CALENDAR_MISSING, EVENT_MISSING, SYNC_OFF }
}
