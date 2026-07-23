package com.untangle.feature.settings.domain.repository

import com.untangle.feature.settings.domain.model.ReportType

/** 신고/피드백 domain contract — no transport type crosses this boundary (Boolean only). */
internal interface ReportRepository {

    /**
     * @param content required non-blank body — the server rejects empty content, so callers pass
     *   the free-text detail or the category label as a fallback.
     */
    suspend fun submitFeedback(reportType: ReportType, content: String): Boolean
}
