package com.untangle.feature.chat.data.repository

import com.untangle.feature.chat.data.mapper.toWire
import com.untangle.feature.chat.data.remote.datasource.ReportRemoteDataSource
import com.untangle.feature.chat.data.remote.dto.ReportRequest
import com.untangle.feature.chat.domain.model.ReportType
import com.untangle.feature.chat.domain.repository.ReportRepository
import javax.inject.Inject

internal class ReportRepositoryImpl @Inject constructor(
    private val remote: ReportRemoteDataSource,
) : ReportRepository {

    override suspend fun submit(
        sessionId: String?,
        sessionText: String?,
        reportType: ReportType,
        content: String,
    ) {
        val request = ReportRequest(
            sessionId = sessionId,
            sessionText = sessionText?.take(20000),
            reportType = reportType.toWire(),
            // 서버는 빈 content를 거절한다 — 세부 입력이 없으면 유형 코드로 채운다(사람이 읽는
            // 라벨이 아니라 wire 코드다: 기기 언어가 신고 몸통을 바꾸면 안 된다).
            content = content.ifBlank { reportType.toWire() }.take(2000),
        )
        remote.submitReport(request)
    }
}
