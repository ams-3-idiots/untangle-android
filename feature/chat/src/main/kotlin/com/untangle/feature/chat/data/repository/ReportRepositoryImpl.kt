package com.untangle.feature.chat.data.repository

import com.untangle.core.common.result.runCatchingCancellable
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
    ): Boolean {
        val request = ReportRequest(
            sessionId = sessionId,
            sessionText = sessionText?.take(20000),
            reportType = reportType.toWire(),
            content = content.take(2000),
        )
        // 취소는 잡지 않는다 — 화면을 떠난 것을 "전송 실패"로 접으면 이미 죽은 스코프에 실패
        // 스낵바가 예약된다.
        return runCatchingCancellable { remote.submitReport(request) }
            .fold(onSuccess = { true }, onFailure = { false })
    }
}

/** 명시적 `when` — enum 리네임이 wire 값을 조용히 바꾸지 않게. */
private fun ReportType.toWire(): String = when (this) {
    ReportType.INACCURATE -> "INACCURATE"
    ReportType.INCOMPLETE_RESPONSE -> "INCOMPLETE_RESPONSE"
    ReportType.CONTENT_REPORT -> "CONTENT_REPORT"
    ReportType.OTHER -> "OTHER"
}
