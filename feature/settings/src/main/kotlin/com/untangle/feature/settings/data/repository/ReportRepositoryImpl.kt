package com.untangle.feature.settings.data.repository

import android.util.Log
import com.untangle.core.common.result.runCatchingCancellable
import com.untangle.core.network.error.HttpResponseException
import com.untangle.feature.settings.data.remote.datasource.ReportRemoteDataSource
import com.untangle.feature.settings.data.remote.dto.ReportRequest
import com.untangle.feature.settings.domain.model.ReportType
import com.untangle.feature.settings.domain.repository.ReportRepository
import java.io.IOException
import javax.inject.Inject

/** `sessionId`/`sessionText`는 chat 경로 전용 필드다. `runCatching` 3계열이 `false`로 수렴한다. */
internal class ReportRepositoryImpl @Inject constructor(
    private val remote: ReportRemoteDataSource,
) : ReportRepository {

    override suspend fun submitFeedback(reportType: ReportType, content: String): Boolean =
        runCatchingCancellable {
            remote.submitReport(
                ReportRequest(
                    sessionId = null,
                    sessionText = null,
                    reportType = reportType.toWire(),
                    // 서버는 빈 content를 거절한다 — 세부 입력이 없으면 유형 코드로 채운다.
                    content = content.ifBlank { reportType.toWire() }.take(MAX_CONTENT_LENGTH),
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

// wire 코드는 feature:chat `toWire()`와 같은 서버 계약 — 정렬 유지.
private fun ReportType.toWire(): String = when (this) {
    ReportType.INACCURATE -> "INACCURATE"
    ReportType.INCOMPLETE_RESPONSE -> "INCOMPLETE_RESPONSE"
    ReportType.CONTENT_REPORT -> "CONTENT_REPORT"
    ReportType.OTHER -> "OTHER"
}
