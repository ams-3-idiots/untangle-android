package com.untangle.feature.settings.data.repository

import com.untangle.feature.settings.data.remote.datasource.ReportRemoteDataSource
import com.untangle.feature.settings.data.remote.dto.ReportRequest
import com.untangle.feature.settings.domain.model.ReportType
import com.untangle.feature.settings.domain.repository.ReportRepository
import javax.inject.Inject

/** `sessionId`/`sessionText`는 chat 경로 전용 필드다. */
internal class ReportRepositoryImpl @Inject constructor(
    private val remote: ReportRemoteDataSource,
) : ReportRepository {

    override suspend fun submit(reportType: ReportType, content: String) {
        remote.submitReport(
            ReportRequest(
                sessionId = null,
                sessionText = null,
                reportType = reportType.toWire(),
                // 서버는 빈 content를 거절한다 — 세부 입력이 없으면 유형 코드로 채운다.
                content = content.ifBlank { reportType.toWire() }.take(MAX_CONTENT_LENGTH),
            ),
        )
    }

    private companion object {
        const val MAX_CONTENT_LENGTH = 2000
    }
}

// wire 코드는 feature:chat `toWire()`와 같은 서버 계약 — 정렬 유지.
private fun ReportType.toWire(): String = when (this) {
    ReportType.INACCURATE -> "INACCURATE"
    ReportType.INCOMPLETE_RESPONSE -> "INCOMPLETE_RESPONSE"
    ReportType.CONTENT_REPORT -> "CONTENT_REPORT"
    ReportType.OTHER -> "OTHER"
}
