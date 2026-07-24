package com.untangle.feature.chat.data.repository

import com.untangle.core.network.error.HttpResponseException
import com.untangle.feature.chat.data.remote.datasource.ReportRemoteDataSource
import com.untangle.feature.chat.data.remote.dto.ReportRequest
import com.untangle.feature.chat.domain.model.ReportType
import com.untangle.feature.chat.domain.repository.ReportRepository
import java.io.IOException
import javax.inject.Inject

/**
 * Remote-only [ReportRepository] — fire-and-forget POST, no local cache. 도메인→DTO 매핑·단일 예외
 * 번역이 여기서 끝난다(behaviour pinned by ReportRepositoryImplTest).
 */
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
        return runCatching { remote.submitReport(request) }.fold(
            onSuccess = { true },
            onFailure = { throwable ->
                // 단일 번역 지점 — 세 실패 계열을 여기서 구분하되, UI가 스낵바 하나뿐이라(재시도 큐
                // 없음) 전부 하나의 실패 신호로 접는다.
                when (throwable) {
                    is HttpResponseException -> false // server rejected (rawCode/status)
                    is IOException -> false // offline / transport
                    else -> false // serialization, null body, etc.
                }
            },
        )
    }
}

/** Domain→wire: the stable API string for the report reason (explicit `when`, never `.name`). */
private fun ReportType.toWire(): String = when (this) {
    ReportType.INACCURATE -> "INACCURATE"
    ReportType.INCOMPLETE_RESPONSE -> "INCOMPLETE_RESPONSE"
    ReportType.CONTENT_REPORT -> "CONTENT_REPORT"
    ReportType.OTHER -> "OTHER"
}
