package com.untangle.feature.login.domain.model

internal data class SampleTask(
    val id: String,
    val title: SampleTaskText,
    val estimatedMinutes: Int,
    val memo: SampleTaskText? = null,
)

internal enum class SampleTaskText {
    SPLIT_TITLE,
    SWIPE_TITLE,
    WIDGET_TITLE,
    WIDGET_MEMO,
    BULK_DELETE_TITLE,
}
