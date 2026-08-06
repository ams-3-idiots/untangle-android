package com.untangle.feature.settings.domain.repository

import com.untangle.feature.settings.domain.model.ReportType

/** 신고/피드백 domain contract — no transport type crosses this boundary (Boolean only). */
internal interface ReportRepository {

    /**
     * @param content 사용자가 적은 세부 내용. 비어 있어도 된다 — 서버가 빈 body를 거절하므로
     *   구현이 [reportType]의 wire 코드로 채운다. 화면 라벨은 로케일에 따라 달라지는 표시용
     *   문구라 payload가 아니다.
     */
    suspend fun submitFeedback(reportType: ReportType, content: String): Boolean
}
