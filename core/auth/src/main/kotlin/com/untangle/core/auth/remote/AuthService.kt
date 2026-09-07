package com.untangle.core.auth.remote

import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.Headers
import retrofit2.http.POST

/**
 * 경로는 **앞 슬래시도 `api/v1` 접두도 없는 상대 경로** — `BuildConfig.BASE_URL`이 이미 `/api/v1/`로
 * 끝나 붙이면 `/api/v1/api/v1/...`이 되어 프록시가 401을 준다.
 *
 * auth-skip 센티널이 붙는 이유: 이 요청의 401이 `TokenAuthenticator`를 깨우면 실패한 갱신을 또
 * 갱신하는 무한 재귀가 되고, 갱신은 mutex를 쥔 채 블로킹하므로 재귀는 곧 데드락이다.
 */
internal interface AuthService {

    /**
     * 익명 세션 발급. 아직 세션이 없을 때 나가는 요청이라 auth-skip이 **반드시** 붙는다: 이 401이
     * `TokenAuthenticator`를 깨우면 발급을 감싼 mutex에 갱신이 재진입해 데드락이 된다. 서버도
     * `Authorization`을 받지 않는다.
     *
     * **멱등하지 않다** — 부를 때마다 새 계정이 생긴다. 호출 조건은
     * [com.untangle.core.auth.TokenManager.ensureGuestSession]이 쥔다.
     */
    @Headers("X-Untangle-Auth-Skip: 1") // = AUTH_SKIP_HEADER (literal required in @Headers)
    @POST("auth/guest")
    suspend fun guest(@Body body: GuestRequestDto): Response<TokenResponseDto>

    @Headers("X-Untangle-Auth-Skip: 1")
    @POST("auth/refresh")
    suspend fun refresh(@Body body: RefreshRequestDto): Response<TokenResponseDto>
}
