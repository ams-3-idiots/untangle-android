package com.untangle.core.network.interceptor

import com.untangle.core.network.AUTH_SKIP_HEADER
import okhttp3.Interceptor
import okhttp3.Response

/**
 * **network 인터셉터로만** 설치한다. network 인터셉터는 401을 [TokenAuthenticator]에 넘기는
 * `RetryAndFollowUpInterceptor`보다 아래에서 돈다 — 그보다 위에서 sentinel을 지우면
 * authenticator가 보는 `response.request`에도 없어 재귀 가드가 발화하지 못하고, refresh 호출의
 * 401이 다시 refresh를 부른다.
 */
internal class AuthSkipStripInterceptor : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        if (request.header(AUTH_SKIP_HEADER) == null) return chain.proceed(request)

        return chain.proceed(
            request.newBuilder()
                .removeHeader(AUTH_SKIP_HEADER)
                .build(),
        )
    }
}
