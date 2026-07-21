package com.untangle.feature.settings.data.remote.service

import com.untangle.feature.settings.data.remote.dto.ReportRequest
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.POST

/**
 * This feature's own Retrofit service, created from the shared [retrofit2.Retrofit] that
 * core:network configures (see [com.untangle.feature.settings.data.di.ReportServiceModule]).
 * Returns the raw [Response] (no CallAdapter, TEA-250) — the RemoteDataSource unwraps it via
 * `checkResponse`. No `@Headers`: Accept / Authorization are core:network interceptor concerns.
 */
internal interface ReportService {

    /** Submit a report/feedback. Success = 204 No Content (body is irrelevant → [Unit]). */
    @POST("report")
    suspend fun postReport(@Body body: ReportRequest): Response<Unit>
}
