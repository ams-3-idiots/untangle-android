package com.untangle.core.network.interceptor

import com.untangle.core.network.AUTH_SKIP_HEADER
import okhttp3.Interceptor
import okhttp3.Response

/**
 * Removes [AUTH_SKIP_HEADER] on the way out so the sentinel never reaches the server.
 *
 * Install as a **network** interceptor only. Network interceptors run below
 * `RetryAndFollowUpInterceptor`, which is what hands a 401 to [TokenAuthenticator]; stripping
 * the sentinel any higher removes it from the `response.request` the authenticator inspects,
 * so its recursion guard can never fire and a 401 on the refresh call refreshes again.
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
