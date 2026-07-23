package com.untangle.feature.chat.domain.model

/**
 * 신고 사유 — 서버가 받는 값은 정확히 이 넷. **선언 순서가 계약**: report modal의 한국어 라벨
 * (`REPORT_TYPE_OPTIONS`, `ChatScreen.kt`)이 index-align되어 `entries[typeIndex]`로 되매핑된다.
 */
internal enum class ReportType { INACCURATE, INCOMPLETE_RESPONSE, CONTENT_REPORT, OTHER }
