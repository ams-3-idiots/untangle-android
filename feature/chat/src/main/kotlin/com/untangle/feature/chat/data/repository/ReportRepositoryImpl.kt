package com.untangle.feature.chat.data.repository

import com.untangle.core.network.error.HttpResponseException
import com.untangle.feature.chat.data.remote.datasource.ReportRemoteDataSource
import com.untangle.feature.chat.data.remote.dto.ReportRequest
import com.untangle.feature.chat.domain.model.ReportType
import com.untangle.feature.chat.domain.repository.ReportRepository
import java.io.IOException
import javax.inject.Inject

/**
 * Remote-only [ReportRepository] [#91] — the chat slice's first `data/remote/` consumer (담기 stays
 * offline over Room; reporting is a fire-and-forget POST with no local cache). This is the ACL
 * boundary: the domain→DTO mapping ([ReportType.toWire]) and the **single** exception→result
 * translation ([runCatching] fold) are confined here, so no transport type (`HttpResponseException`,
 * `IOException`, `ReportRequest`) leaks past `data/repository/`.
 *
 * Per api-dto-code-gen §7 the fold distinguishes the three failure families (HTTP / offline / other)
 * in one place; because the UI shows a single "전송 실패" snackbar they all collapse to `false`.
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
                // Single translation point (api-dto-code-gen §7). The three families are
                // distinguished here for clarity/logging, but all collapse to one failure signal
                // because the UI surfaces a single snackbar (no retry queue).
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
