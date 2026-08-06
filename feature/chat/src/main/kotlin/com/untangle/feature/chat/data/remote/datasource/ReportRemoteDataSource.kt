package com.untangle.feature.chat.data.remote.datasource

import com.untangle.core.network.checkResponse
import com.untangle.feature.chat.data.remote.dto.ReportRequest
import com.untangle.feature.chat.data.remote.service.ReportService
import javax.inject.Inject

internal class ReportRemoteDataSource @Inject constructor(
    private val service: ReportService,
) {
    suspend fun submitReport(request: ReportRequest) {
        checkResponse(service.submitReport(request))
    }
}
