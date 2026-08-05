package com.untangle.feature.settings.domain.model

/**
 * Feedback categories — feature-owned copy(강한 디커플링), wire codes는 feature:chat 신고 경로와
 * 공유하는 4종 서버 계약. **Declaration order is load-bearing**: `feedbackTypeOptions()`
 * (`SettingsScreen`)와 인덱스 정렬 — the ViewModel resolves via `entries[index]`, so the two
 * lists must stay in the same order.
 */
internal enum class ReportType { INACCURATE, INCOMPLETE_RESPONSE, CONTENT_REPORT, OTHER }
