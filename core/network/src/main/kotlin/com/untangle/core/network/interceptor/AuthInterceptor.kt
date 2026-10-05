package com.untangle.core.network.interceptor

import okhttp3.Interceptor
import okhttp3.Response

/**
 * 재귀 방지 sentinel — `core:auth`가 auth 엔드포인트(익명 발급/갱신) 요청에만 붙인다. 이 헤더가
 * 달린 401은 refresh를 건너뛴다(refresh 실패를 또 refresh하면 무한 재귀 + refresh가 쥔 mutex
 * 재진입 = 데드락). wire 직전 [AuthSkipStripInterceptor]가 제거한다.
 */
const val AUTH_SKIP_HEADER = "X-Untangle-Auth-Skip"

/**
 * Auth seam. `null` = 요청을 미인증으로 내보낸다. **non-suspend** — 동기 OkHttp `Interceptor`가
 * `runBlocking` 없이 읽어야 한다.
 */
fun interface TokenProvider {
    fun token(): String?
}

/**
 * sentinel은 여기서 **읽기만** 한다 — `RetryAndFollowUpInterceptor` 위에서 지우면
 * [com.untangle.core.network.authenticator.TokenAuthenticator]가 검사하는 요청에서 사라져 재귀
 * 가드가 발화하지 못한다. 제거는 그보다 아래인 [AuthSkipStripInterceptor] 몫이다.
 */
internal class AuthInterceptor(
    private val tokenProvider: TokenProvider,
) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val original = chain.request()
        if (original.header(AUTH_SKIP_HEADER) != null) return chain.proceed(original)

        val token = tokenProvider.token() ?: return chain.proceed(original)
        return chain.proceed(
            original.newBuilder()
                .header("Authorization", "Bearer $token")
                .build(),
        )
    }
}
