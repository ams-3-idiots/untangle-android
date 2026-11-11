package com.untangle.core.calendar.model

data class ProviderCalendar(
    val info: CalendarInfo,
    val displayName: String?,
    val color: Int?,
    val isWritable: Boolean,
    val isLocal: Boolean,
    val isPrimary: Boolean,
)

data class CalendarInfo(
    val accountName: String,
    val accountType: String,
    val calendarSyncId: String?,
    val deviceCalendarId: Long,
)
