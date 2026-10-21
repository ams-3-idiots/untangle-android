package com.untangle.feature.settings.domain.model

/**
 * **선언 순서가 계약이다** — ViewModel이 `entries[index]`로 해석하므로 `SettingsScreen`의
 * `feedbackTypeOptions()`와 같은 순서를 유지해야 한다.
 */
internal enum class ReportType { INACCURATE, INCOMPLETE_RESPONSE, CONTENT_REPORT, OTHER }
