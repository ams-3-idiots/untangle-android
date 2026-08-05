package com.untangle.feature.chat.domain.model

/**
 * 선언 순서가 계약 — `ChatScreen.kt`의 `REPORT_TYPE_OPTIONS` 라벨과 index-align되어
 * `entries[typeIndex]`로 되매핑된다(리네임·재정렬 시 동반 수정).
 */
internal enum class ReportType { INACCURATE, INCOMPLETE_RESPONSE, CONTENT_REPORT, OTHER }
