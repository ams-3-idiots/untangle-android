package com.untangle.core.network.interceptor

import com.untangle.core.network.AUTH_SKIP_HEADER
import com.untangle.core.network.TokenProvider
import okhttp3.Interceptor
import okhttp3.Response

/**
 * Reads [TokenProvider.token] synchronously and, when non-null, attaches
 * `Authorization: Bearer <token>`; when null the request goes out unauthenticated.
 * Requests bearing [AUTH_SKIP_HEADER] (the auth endpoints themselves) are sent
 * unauthenticated.
 *
 * The sentinel is only **read** here, never removed: stripping it above
 * `RetryAndFollowUpInterceptor` would hide it from [TokenAuthenticator]'s recursion guard.
 * [AuthSkipStripInterceptor] removes it further down instead.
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
