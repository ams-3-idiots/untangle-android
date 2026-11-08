package com.untangle.core.calendar.model

data class DeviceCalendarType(
    val info: CalendarInfo,
    val displayName: String?,
    val color: Int?,
    val isWritable: Boolean,
    val isLocal: Boolean,
    val isPrimary: Boolean,
)
