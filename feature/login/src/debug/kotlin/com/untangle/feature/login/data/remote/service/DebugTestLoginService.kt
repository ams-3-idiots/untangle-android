package com.untangle.feature.login.data.remote.service

import com.untangle.feature.login.data.remote.dto.LoginResponseDto
import kotlinx.serialization.Serializable
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.Headers
import retrofit2.http.POST

/**
 * `src/debug`에만 있어 엔드포인트도 키도 release에 실리지 않는다. auth-skip 센티널이 붙는 이유 —
 * 여기서 난 401이 `TokenAuthenticator`를 깨우면 안 된다(콜드스타트엔 refresh 토큰이 없다).
 * 경로에 `api/v1` 접두가 없는 것은 `BASE_URL`이 이미 `/api/v1/`로 끝나기 때문이다.
 */
internal interface DebugTestLoginService {

    @Headers("X-Untangle-Auth-Skip: 1")
    @POST("auth/test-login")
    suspend fun testLogin(@Body body: DebugTestLoginRequestDto): Response<LoginResponseDto>
}

@Serializable
internal data class DebugTestLoginRequestDto(
    val testKey: String,
    val deviceInfo: String,
)
