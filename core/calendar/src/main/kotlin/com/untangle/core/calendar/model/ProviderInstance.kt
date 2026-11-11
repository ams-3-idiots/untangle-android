package com.untangle.core.calendar.model

data class ProviderInstance(
    val eventId: Long,
    val beginMillis: Long,
    val endMillis: Long,
    val isAllDay: Boolean,
    val timeZone: String?,
    val originalStartMillis: Long,
    val originalEventId: Long?,
    val iCalUid: String?,
    val syncId: String?,
    val originalSyncId: String?,
    val title: String?,
    val location: String?,
    val description: String?,
    val rrule: String?,
    /** 제공자 상태 상수라 부르는 쪽에 내놓지 않는다. 새 예외 회차에 원래 일정의 상태를 옮길 때만 쓴다. */
    internal val status: Int? = null,
) {
    companion object {
        const val ORIGINAL_START_OF_NON_RECURRING_EVENT = 0L
    }
}
