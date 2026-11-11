package com.untangle.core.calendar.model

/** 회차 하나는 ([eventId], [originalStartMillis])로 가린다. 둘 다 기기 안에서만 통한다. */
data class ProviderInstance(
    val eventId: Long,
    val beginMillis: Long,
    val endMillis: Long,
    val isAllDay: Boolean,
    val timeZone: String?,
    /** 예외 회차는 `ORIGINAL_INSTANCE_TIME`, 반복 일정의 회차는 `BEGIN`, 반복이 아닌 일정은 [ORIGINAL_START_OF_NON_RECURRING_EVENT]다. */
    val originalStartMillis: Long,
    /** 예외 회차가 속한 원래 반복 일정의 기기 안 번호. 예외 회차가 아니면 null이다. */
    val originalEventId: Long?,
    /** `UID_2445`. Google 일정은 기기에서 비어 있다. */
    val iCalUid: String?,
    val syncId: String?,
    /** 예외 회차가 속한 원래 반복 일정의 `_SYNC_ID`. */
    val originalSyncId: String?,
    val title: String?,
    val location: String?,
    val description: String?,
    val rrule: String?,
) {
    companion object {
        const val ORIGINAL_START_OF_NON_RECURRING_EVENT = 0L
    }
}
