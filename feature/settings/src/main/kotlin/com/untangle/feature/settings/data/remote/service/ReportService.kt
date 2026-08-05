package com.untangle.feature.settings.data.remote.service

import com.untangle.feature.settings.data.remote.dto.ReportRequest
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.POST

internal interface ReportService {

    @POST("report")
    suspend fun postReport(@Body body: ReportRequest): Response<Unit>
}
