package com.untangle.feature.chat.domain.repository

import com.untangle.feature.chat.domain.model.ReportType

/**
 * The chat slice's remote report seam — AI 응답 신고를 `POST report`로 제출한다. [ChatRepository]
 * (Room=SSOT)와 달리 fire-and-forget POST(no cache, no retry queue)라 결과는 단일 성공/실패로
 * 접힌다(UI는 스낵바 하나).
 */
internal interface ReportRepository {

    /**
     * POST the report. [sessionId]는 서버 AI 세션 id(없으면 null); [content]는 non-blank 필수 —
     * 서버가 빈 `content`를 거절하므로 호출자가 폴백(사유 라벨)까지 책임진다. Returns `true` on a
     * 2xx ack, `false` on any failure — 세 실패 계열 모두 하나로 접힌다(UI 스낵바 하나).
     */
    suspend fun submit(
        sessionId: String?,
        sessionText: String?,
        reportType: ReportType,
        content: String,
    ): Boolean
}
