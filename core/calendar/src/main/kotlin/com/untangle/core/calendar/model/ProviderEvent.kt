package com.untangle.core.calendar.model

internal class ProviderEvent(
    val id: Long,
    val dtStart: Long,
    val status: Int?,
    val isRecurring: Boolean,
    val originalId: Long?,
)
