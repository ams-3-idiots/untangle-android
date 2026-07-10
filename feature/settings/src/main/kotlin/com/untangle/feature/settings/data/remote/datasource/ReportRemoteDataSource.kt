package com.untangle.feature.settings.data.remote.datasource

import com.untangle.core.network.checkResponse
import com.untangle.feature.settings.data.remote.dto.ReportRequest
import com.untangle.feature.settings.data.remote.service.ReportService
import javax.inject.Inject

/**
 * Thin remote seam (api-dto-code-gen §4.5): calls [ReportService] and unwraps the [Response]
 * via `checkResponse` only. It returns [Unit] and lets exceptions propagate untouched — the
 * `runCatching` in [com.untangle.feature.settings.data.repository.ReportRepositoryImpl] is the
 * single failure-translation point (`HttpResponseException` for non-2xx / `IOException` for
 * offline / other for null-body etc.).
 */
internal class ReportRemoteDataSource @Inject constructor(
    private val service: ReportService,
) {
    suspend fun submitReport(body: ReportRequest) {
        // checkResponse: 2xx → Unit; non-2xx → HttpResponseException; IOException propagates as-is.
        checkResponse(service.postReport(body))
    }
}
