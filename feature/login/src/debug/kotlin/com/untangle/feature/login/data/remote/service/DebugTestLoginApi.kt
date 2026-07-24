package com.untangle.feature.login.data.remote.service

import com.untangle.feature.login.data.remote.dto.TokenResponseDto
import kotlinx.serialization.Serializable
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.Headers
import retrofit2.http.POST

/**
 * Debug-only `POST auth/test-login` service — `src/debug`에만 있어 엔드포인트도 키도 release에
 * 실리지 않는다. Auth-skip sentinel: a 401 here must not spin up the `TokenAuthenticator`
 * (no refresh token at cold start). Path: no `api/v1` prefix — `BASE_URL`이 이미 `/api/v1/`.
 */
internal interface DebugTestLoginApi {

    @Headers("X-Untangle-Auth-Skip: 1")
    @POST("auth/test-login")
    suspend fun testLogin(@Body body: DebugTestLoginRequestDto): Response<TokenResponseDto>
}

@Serializable
internal data class DebugTestLoginRequestDto(
    val testKey: String,
    val deviceInfo: String,
)
