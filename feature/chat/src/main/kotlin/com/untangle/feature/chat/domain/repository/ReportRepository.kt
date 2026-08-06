package com.untangle.feature.chat.domain.repository

import com.untangle.feature.chat.domain.model.ReportType

internal interface ReportRepository {

    /**
     * [content]는 non-blank 필수 — 서버가 빈 `content`를 거절하므로 호출자가 폴백(사유 라벨)까지
     * 책임진다. [sessionId]는 서버 AI 세션 id(없으면 null).
     */
    suspend fun submit(
        sessionId: String?,
        sessionText: String?,
        reportType: ReportType,
        content: String,
    ): Boolean
}
