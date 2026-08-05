package com.untangle.feature.settings.domain.model

/**
 * **선언 순서가 load-bearing** — `SettingsScreen`의 `FEEDBACK_TYPE_OPTIONS`와 인덱스로 정렬돼
 * 있고 ViewModel이 `entries[index]`로 해석한다. 두 목록은 같은 순서를 유지해야 한다.
 */
internal enum class ReportType { INACCURATE, INCOMPLETE_RESPONSE, CONTENT_REPORT, OTHER }
