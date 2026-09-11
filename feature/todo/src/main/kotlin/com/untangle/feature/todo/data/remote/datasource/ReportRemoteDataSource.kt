package com.untangle.feature.todo.data.remote.datasource

import com.untangle.core.network.checkResponse
import com.untangle.feature.todo.data.remote.dto.ReportRequest
import com.untangle.feature.todo.data.remote.service.ReportService
import javax.inject.Inject

internal class ReportRemoteDataSource @Inject constructor(
    private val service: ReportService,
) {
    suspend fun submitReport(body: ReportRequest) {
        checkResponse(service.postReport(body))
    }
}
