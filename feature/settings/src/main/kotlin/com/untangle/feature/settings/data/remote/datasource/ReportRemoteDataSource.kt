package com.untangle.feature.settings.data.remote.datasource

import com.untangle.core.network.checkResponse
import com.untangle.feature.settings.data.remote.dto.ReportRequest
import com.untangle.feature.settings.data.remote.service.ReportService
import javax.inject.Inject

/** Thin remote seam — `checkResponse` unwrap only; exceptions propagate to the Repository(단일 번역 지점). */
internal class ReportRemoteDataSource @Inject constructor(
    private val service: ReportService,
) {
    suspend fun submitReport(body: ReportRequest) {
        checkResponse(service.postReport(body))
    }
}
