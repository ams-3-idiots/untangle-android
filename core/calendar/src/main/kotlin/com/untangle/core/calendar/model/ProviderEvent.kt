package com.untangle.core.calendar.model

/** 일정 표(`Events`)의 행 하나다. 회차는 [ProviderInstance]다. */
internal class ProviderEvent(
    val id: Long,
    val dtStart: Long,
    val status: Int?,
    val isRecurring: Boolean,
    val originalId: Long?,
)
