package com.untangle.core.network.interceptor

import com.untangle.core.network.AUTH_SKIP_HEADER
import com.untangle.core.network.TokenProvider
import okhttp3.Interceptor
import okhttp3.Response

/**
 * Reads [TokenProvider.token] synchronously and, when non-null, attaches
 * `Authorization: Bearer <token>`. When null the request is sent unauthenticated.
 * Internal to `:core:network` — installed on the shared OkHttp stack.
 *
 * Requests bearing [AUTH_SKIP_HEADER] (the auth endpoints themselves — login /
 * token refresh) are sent unauthenticated **and** with the sentinel removed, so
 * no `Authorization` header is attached and the sentinel never reaches the server.
 */
internal class AuthInterceptor(
    private val tokenProvider: TokenProvider,
) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val original = chain.request()
        // Auth endpoints opt out of bearer-attach; strip the sentinel so it never
        // reaches the server.
        if (original.header(AUTH_SKIP_HEADER) != null) {
            return chain.proceed(
                original.newBuilder()
                    .removeHeader(AUTH_SKIP_HEADER)
                    .build(),
            )
        }
        val token = tokenProvider.token()
        val request = if (token != null) {
            original.newBuilder()
                .header("Authorization", "Bearer $token")
                .build()
        } else {
            original
        }
        return chain.proceed(request)
    }
}
