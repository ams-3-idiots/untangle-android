package com.untangle.feature.login.data.remote.service

import com.untangle.feature.login.data.remote.dto.LoginRequestDto
import com.untangle.feature.login.data.remote.dto.LoginResponseDto
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.POST

/**
 * 경로는 **앞 슬래시도 `api/v1` 접두도 없는 상대 경로** — `BuildConfig.BASE_URL`이 이미 `/api/v1/`로
 * 끝나 붙이면 `/api/v1/api/v1/...`이 되어 프록시가 401을 준다.
 *
 * `auth/refresh`는 여기 없다 — 토큰 갱신은 `:core:auth`가 소유한다.
 */
internal interface LoginService {

    @POST("auth/login")
    suspend fun login(@Body body: LoginRequestDto): Response<LoginResponseDto>
}
