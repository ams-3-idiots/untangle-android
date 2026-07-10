package com.untangle.feature.chat.data.remote.datasource

import com.untangle.core.network.checkResponse
import com.untangle.feature.chat.data.remote.dto.ReportRequest
import com.untangle.feature.chat.data.remote.service.ReportService
import javax.inject.Inject

/**
 * Thin remote seam [#91]: calls [ReportService] and unwraps the `Response<Unit>` through
 * core:network's [checkResponse] (2xx → returns, non-2xx → throws
 * [com.untangle.core.network.error.HttpResponseException]). It **does not** catch anything —
 * exceptions (`HttpResponseException` / `IOException` / other) propagate as-is; the single
 * translation point is [com.untangle.feature.chat.data.repository.ReportRepositoryImpl]'s
 * `runCatching` (api-dto-code-gen §4.5/§7). `@Inject` constructor — no provider needed; only the
 * [ReportService] is provided (ChatServiceModule).
 */
internal class ReportRemoteDataSource @Inject constructor(
    private val service: ReportService,
) {
    /** POST the report; unwraps 2xx or throws on failure (propagated, never caught here). */
    suspend fun submitReport(request: ReportRequest) {
        checkResponse(service.submitReport(request))
    }
}
