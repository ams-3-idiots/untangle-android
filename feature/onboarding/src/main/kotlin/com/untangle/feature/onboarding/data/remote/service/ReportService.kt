package com.untangle.feature.onboarding.data.remote.service

import com.untangle.feature.onboarding.data.remote.dto.ReportRequest
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.POST

/** 경로는 앞슬래시 없는 상대 경로 — baseUrl이 이미 `.../api/v1/`로 끝난다. */
internal interface ReportService {

    @POST("report")
    suspend fun submitReport(@Body body: ReportRequest): Response<Unit>
}
