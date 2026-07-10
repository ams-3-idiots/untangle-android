package com.untangle.feature.settings.domain.model

/**
 * Feedback categories for the settings "피드백 보내기" report (#91). Feature-owned — settings
 * keeps its own copy rather than sharing chat's report classification (strong decoupling, #92).
 *
 * **Declaration order is load-bearing**: it is index-aligned with the label list the report
 * sheet renders (`FEEDBACK_TYPE_OPTIONS` in `SettingsScreen`). The sheet emits the picked
 * option's index, and the ViewModel resolves it back to a [ReportType] via `entries[index]` —
 * keep the two lists in the same order.
 */
internal enum class ReportType {
    HARMFUL_CONTENT,
    INACCURATE,
    INCOMPLETE,
    UI_BUG,
    OTHER,
}
