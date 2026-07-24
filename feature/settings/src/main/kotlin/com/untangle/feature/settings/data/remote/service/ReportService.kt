package com.untangle.feature.settings.data.remote.service

import com.untangle.feature.settings.data.remote.dto.ReportRequest
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.POST

/**
 * Feature-owned Retrofit service. No `@Headers`: Accept/Authorization are core:network
 * interceptor concerns. 경로는 앞슬래시 없는 상대 경로(baseUrl이 `/api/v1/`로 끝남).
 */
internal interface ReportService {

    /** Success = 204 No Content → [Unit]. */
    @POST("report")
    suspend fun postReport(@Body body: ReportRequest): Response<Unit>
}
