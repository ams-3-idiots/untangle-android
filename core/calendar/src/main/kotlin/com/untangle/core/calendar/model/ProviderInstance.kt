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
) {
    companion object {
        const val ORIGINAL_START_OF_NON_RECURRING_EVENT = 0L
    }
}
