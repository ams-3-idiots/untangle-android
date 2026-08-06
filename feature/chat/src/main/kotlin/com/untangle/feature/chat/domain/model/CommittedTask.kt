package com.untangle.feature.chat.domain.model

import com.untangle.core.common.model.Importance

internal data class CommittedTask(
    val title: String,
    val memo: String?,
    val importance: Importance,
    val estimatedMinutes: Int?,
    val dueDate: String?,
    val dueTime: String?,
    val reminderMinutesBefore: Int?,
    /** 담기 시 `rawInput`보다 우선, null이면 repository가 rawInput으로 폴백. */
    val sourceExcerpt: String?,
)
