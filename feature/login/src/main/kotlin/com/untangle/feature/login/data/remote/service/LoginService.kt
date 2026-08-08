package com.untangle.feature.login.data.remote.service

import com.untangle.feature.login.data.remote.dto.LoginRequestDto
import com.untangle.feature.login.data.remote.dto.LoginResponseDto
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.Headers
import retrofit2.http.POST

/**
 * 경로는 **앞 슬래시도 `api/v1` 접두도 없는 상대 경로** — `BuildConfig.BASE_URL`이 이미 `/api/v1/`로
 * 끝나 붙이면 `/api/v1/api/v1/...`이 되어 프록시가 401을 준다.
 *
 * `auth/refresh`는 여기 없다 — 토큰 갱신은 `:core:auth`가 소유한다.
 *
 * auth-skip 센티널이 붙는 이유: 교환은 **아직 세션이 없을 때** 나가는 요청이라 그 401이
 * `TokenAuthenticator`를 깨우면 갱신할 대상도 없이 강제 로그아웃 경로를 밟는다.
 */
internal interface LoginService {

    @Headers("X-Untangle-Auth-Skip: 1") // = AUTH_SKIP_HEADER (literal required in @Headers)
    @POST("auth/login")
    suspend fun login(@Body body: LoginRequestDto): Response<LoginResponseDto>
}
