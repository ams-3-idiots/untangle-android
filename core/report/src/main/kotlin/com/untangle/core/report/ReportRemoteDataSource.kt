package com.untangle.core.report

import com.untangle.core.network.checkResponse
import javax.inject.Inject

/** `POST report` 한 엔드포인트를 chat·settings·todo가 함께 쓴다. 실패는 잡지 않고 던진다. */
class ReportRemoteDataSource @Inject internal constructor(
    private val service: ReportService,
) {
    /**
     * 서버 상한(`content` 2000자, `sessionText` 20000자)에 맞춰 자른다. 서버는 빈 `content`를
     * 거절하므로 비어 있으면 [reportType]을 채운다 — 사람이 읽는 라벨이 아니라 wire 코드여야
     * 기기 언어가 신고 본문을 바꾸지 않는다.
     */
    suspend fun submit(
        reportType: String,
        content: String,
        sessionId: String? = null,
        sessionText: String? = null,
    ) {
        val body = ReportRequestDto(
            sessionId = sessionId,
            sessionText = sessionText?.take(MAX_SESSION_TEXT_LENGTH),
            reportType = reportType,
            content = content.ifBlank { reportType }.take(MAX_CONTENT_LENGTH),
        )
        checkResponse(service.postReport(body))
    }

    companion object {
        const val MAX_CONTENT_LENGTH = 2000
        private const val MAX_SESSION_TEXT_LENGTH = 20000
    }
}
