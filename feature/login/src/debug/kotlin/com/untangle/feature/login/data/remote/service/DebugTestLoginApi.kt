package com.untangle.feature.login.data.remote.service

import com.untangle.feature.login.data.remote.dto.TokenResponseDto
import kotlinx.serialization.Serializable
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.Headers
import retrofit2.http.POST

/**
 * Debug-only service for the backend's `POST auth/test-login` shortcut — exchanges a shared
 * `TEST_KEY` for a real session so developers can skip the Google sign-in screen.
 *
 * Lives in `src/debug` so neither the endpoint nor the key reaches the release artifact.
 * Carries the auth-skip sentinel like the other auth calls: a 401 here must not spin up the
 * `TokenAuthenticator` (there is no refresh token to rotate at cold start).
 *
 * Path is relative with **no `api/v1` prefix** — `BASE_URL` already ends in `/api/v1/` (#120).
 */
internal interface DebugTestLoginApi {

    @Headers("X-Untangle-Auth-Skip: 1")
    @POST("auth/test-login")
    suspend fun testLogin(@Body body: DebugTestLoginRequestDto): Response<TokenResponseDto>
}

/** Request body for `POST auth/test-login`. Debug bootstrap only. */
@Serializable
internal data class DebugTestLoginRequestDto(
    val testKey: String,
    val deviceInfo: String,
)
