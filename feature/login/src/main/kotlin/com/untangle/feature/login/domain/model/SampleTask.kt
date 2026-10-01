package com.untangle.feature.login.domain.model

internal data class SampleTask(
    val id: String,
    val title: SampleTaskText,
    val parentId: String? = null,
    val estimatedMinutes: Int? = null,
    val memo: SampleTaskText? = null,
)

internal enum class SampleTaskText {
    SPLIT_TITLE,
    SPLIT_STEP_1,
    SPLIT_STEP_2,
    SPLIT_STEP_3,
    REMINDER_TITLE,
    WIDGET_TITLE,
    WIDGET_MEMO,
}
