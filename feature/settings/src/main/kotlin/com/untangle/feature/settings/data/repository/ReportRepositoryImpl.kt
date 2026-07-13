package com.untangle.feature.settings.data.repository

import android.util.Log
import com.untangle.core.network.error.HttpResponseException
import com.untangle.feature.settings.data.remote.datasource.ReportRemoteDataSource
import com.untangle.feature.settings.data.remote.dto.ReportRequest
import com.untangle.feature.settings.domain.model.ReportType
import com.untangle.feature.settings.domain.repository.ReportRepository
import java.io.IOException
import javax.inject.Inject

/**
 * [ReportRepository] implementation (#91, re-synced to the real backend #120). Builds the
 * [ReportRequest] (settings path fixes `sessionId` / `sessionText` to `null`), hands it to the
 * remote seam, and translates the outcome to a success/failure boolean.
 *
 * `runCatching` is the **single** transport-error translation point (contract §4-B, TEA-250):
 * the three failure families — `HttpResponseException` (non-2xx), `IOException` (offline), and
 * any other throwable (null body, serialization) — are all logged distinctly but collapse to
 * `false`, since the settings feedback UX only shows a generic success/failure snackbar.
 */
internal class ReportRepositoryImpl @Inject constructor(
    private val remote: ReportRemoteDataSource,
) : ReportRepository {

    override suspend fun submitFeedback(reportType: ReportType, content: String): Boolean =
        runCatching {
            remote.submitReport(
                ReportRequest(
                    sessionId = null,
                    sessionText = null,
                    reportType = reportType.toWire(),
                    content = content.take(MAX_CONTENT_LENGTH),
                ),
            )
        }.fold(
            onSuccess = { true },
            onFailure = { e ->
                when (e) {
                    is HttpResponseException ->
                        Log.w(TAG, "report rejected by server (${e.rawCode}) ${e.errorRequestUrl}", e)
                    is IOException ->
                        Log.w(TAG, "report failed — offline/transport", e)
                    else ->
                        Log.w(TAG, "report failed — unexpected", e)
                }
                false
            },
        )

    private companion object {
        const val TAG = "UntangleReport"
        const val MAX_CONTENT_LENGTH = 2000
    }
}

/**
 * Domain→wire ACL for the report category. `POST report` is shared with the chat report path, so
 * the wire codes must stay aligned with feature:chat's `ReportType.toWire()` (4-way contract #120).
 */
private fun ReportType.toWire(): String = when (this) {
    ReportType.INACCURATE -> "INACCURATE"
    ReportType.INCOMPLETE_RESPONSE -> "INCOMPLETE_RESPONSE"
    ReportType.CONTENT_REPORT -> "CONTENT_REPORT"
    ReportType.OTHER -> "OTHER"
}
