package com.untangle.feature.chat.domain.repository

import com.untangle.feature.chat.domain.model.ReportType

internal interface ReportRepository {

    /** [sessionId]는 서버 AI 세션 id(없으면 null). */
    suspend fun submit(
        sessionId: String?,
        sessionText: String?,
        reportType: ReportType,
        content: String,
    ): Boolean
}
