package com.untangle.core.network.interceptor

import com.untangle.core.network.AUTH_SKIP_HEADER
import com.untangle.core.network.TokenProvider
import okhttp3.Interceptor
import okhttp3.Response

/**
 * sentinel은 여기서 **읽기만** 한다 — `RetryAndFollowUpInterceptor` 위에서 지우면
 * [TokenAuthenticator]가 검사하는 요청에서 사라져 재귀 가드가 발화하지 못한다. 제거는 그보다
 * 아래인 [AuthSkipStripInterceptor] 몫이다.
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
