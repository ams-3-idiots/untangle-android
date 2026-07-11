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
 * [ReportRepository] implementation (#91). Builds the [ReportRequest] (settings path fixes
 * `sessionId` / `conversationText` to `null`), hands it to the remote seam, and translates the
 * outcome to a success/failure boolean.
 *
 * `runCatching` is the **single** transport-error translation point (contract §4-B, TEA-250):
 * the three failure families — `HttpResponseException` (non-2xx), `IOException` (offline), and
 * any other throwable (null body, serialization) — are all logged distinctly but collapse to
 * `false`, since the settings feedback UX only shows a generic success/failure snackbar.
 */
internal class ReportRepositoryImpl @Inject constructor(
    private val remote: ReportRemoteDataSource,
) : ReportRepository {

    override suspend fun submitFeedback(reportType: ReportType, reportText: String?): Boolean =
        runCatching {
            remote.submitReport(
                ReportRequest(
                    sessionId = null,
                    conversationText = null,
                    reportType = reportType.toWire(),
                    reportText = reportText,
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
    }
}

/**
 * Domain→wire ACL for the report category. `POST /reports` is shared with the chat report path,
 * so the wire codes must stay aligned with feature:chat's `ReportType.toWire()` (#91 QA LOW-1).
 */
private fun ReportType.toWire(): String = when (this) {
    ReportType.HARMFUL_CONTENT -> "harmful_content"
    ReportType.INACCURATE -> "inaccurate"
    ReportType.INCOMPLETE -> "incomplete"
    ReportType.UI_BUG -> "ui_bug"
    ReportType.OTHER -> "other"
}
