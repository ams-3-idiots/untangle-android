package com.untangle.feature.login.data.remote.service

import com.untangle.feature.login.data.remote.dto.LoginRequestDto
import com.untangle.feature.login.data.remote.dto.RefreshRequestDto
import com.untangle.feature.login.data.remote.dto.TokenResponseDto
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.Headers
import retrofit2.http.POST

/**
 * The feature-owned Retrofit service for the auth endpoints, built from the shared [retrofit2.Retrofit]
 * core:network injects (see `LoginServiceModule`). Returns `Response<Dto>` per the TEA-250 contract —
 * `checkResponse` unwraps (non-2xx → HttpResponseException), the datasource is the only unwrap point.
 *
 * `refresh`/`logout` carry the recursion-guard sentinel header
 * ([com.untangle.core.network.AUTH_SKIP_HEADER] = `"X-Untangle-Auth-Skip"`, a literal here because
 * `@Headers` needs a compile-time constant) so the auth machinery never tries to authenticate or
 * refresh the auth calls themselves. Login is unauthenticated by nature; refresh must skip the
 * TokenAuthenticator (refreshing a failed refresh would recurse forever).
 */
internal interface LoginApi {

    @POST("api/v1/auth/login")
    suspend fun login(@Body body: LoginRequestDto): Response<TokenResponseDto>

    @Headers("X-Untangle-Auth-Skip: 1") // = AUTH_SKIP_HEADER (literal required in @Headers)
    @POST("api/v1/auth/refresh")
    suspend fun refresh(@Body body: RefreshRequestDto): Response<TokenResponseDto>

    @Headers("X-Untangle-Auth-Skip: 1")
    @POST("api/v1/auth/logout")
    suspend fun logout(@Body body: RefreshRequestDto): Response<Unit>
}
