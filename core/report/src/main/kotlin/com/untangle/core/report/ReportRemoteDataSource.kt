package com.untangle.core.report

import com.untangle.core.network.checkResponse
import javax.inject.Inject

class ReportRemoteDataSource @Inject internal constructor(
    private val service: ReportService,
) {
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
