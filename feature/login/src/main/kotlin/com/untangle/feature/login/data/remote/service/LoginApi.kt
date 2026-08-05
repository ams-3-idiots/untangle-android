package com.untangle.feature.login.data.remote.service

import com.untangle.feature.login.data.remote.dto.LoginRequestDto
import com.untangle.feature.login.data.remote.dto.RefreshRequestDto
import com.untangle.feature.login.data.remote.dto.TokenResponseDto
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.Headers
import retrofit2.http.POST

/**
 * 경로는 **앞 슬래시도 `api/v1` 접두도 없는 상대 경로** — `BuildConfig.BASE_URL`이 이미 `/api/v1/`로
 * 끝나 붙이면 `/api/v1/api/v1/...`이 되어 프록시가 401을 준다. `refresh`/`logout`은
 * [com.untangle.core.network.AUTH_SKIP_HEADER]를 달아 auth 호출 자체는 refresh를 타지 않는다 —
 * 실패한 refresh를 다시 refresh하면 무한 재귀다.
 */
internal interface LoginApi {

    @POST("auth/login")
    suspend fun login(@Body body: LoginRequestDto): Response<TokenResponseDto>

    @Headers("X-Untangle-Auth-Skip: 1") // = AUTH_SKIP_HEADER (literal required in @Headers)
    @POST("auth/refresh")
    suspend fun refresh(@Body body: RefreshRequestDto): Response<TokenResponseDto>

    @Headers("X-Untangle-Auth-Skip: 1")
    @POST("auth/logout")
    suspend fun logout(@Body body: RefreshRequestDto): Response<Unit>
}
