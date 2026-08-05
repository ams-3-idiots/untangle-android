package com.untangle.feature.settings.domain.repository

import com.untangle.feature.settings.domain.model.ReportType

internal interface ReportRepository {

    /** @param content non-blank 필수 — 서버가 빈 내용을 거절하므로 호출부가 라벨로 폴백한다. */
    suspend fun submitFeedback(reportType: ReportType, content: String): Boolean
}
