package com.untangle.feature.chat.data.remote.service

import com.untangle.feature.chat.data.remote.dto.ReportRequest
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.POST

/**
 * The chat feature's own Retrofit service for report submission [#91], created from the shared
 * [retrofit2.Retrofit] core:network injects (see `ChatServiceModule`). Reports go to `POST report`
 * on the same baseUrl as the AI conversation backend — the self-hosted AI proxy ([#120]).
 *
 * Returns `Response<Unit>` (no meaningful response body — the server only acks): non-2xx surfaces as
 * an [com.untangle.core.network.error.HttpResponseException] when the datasource unwraps it via
 * `checkResponse`, and offline/transport failures propagate as `IOException`. No `@Headers` here —
 * `Accept`/`Authorization` are core:network interceptor concerns (api-dto-code-gen §4).
 */
internal interface ReportService {

    @POST("report")
    suspend fun submitReport(@Body body: ReportRequest): Response<Unit>
}
