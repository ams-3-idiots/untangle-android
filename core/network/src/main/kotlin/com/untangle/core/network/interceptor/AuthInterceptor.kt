package com.untangle.core.network.interceptor

import com.untangle.core.network.TokenProvider
import okhttp3.Interceptor
import okhttp3.Response

/**
 * Reads [TokenProvider.token] synchronously and, when non-null, attaches
 * `Authorization: Bearer <token>`. When null the request is sent unauthenticated.
 * Internal to `:core:network` — installed on the shared OkHttp stack.
 */
internal class AuthInterceptor(
    private val tokenProvider: TokenProvider,
) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val token = tokenProvider.token()
        val request = if (token != null) {
            chain.request().newBuilder()
                .header("Authorization", "Bearer $token")
                .build()
        } else {
            chain.request()
        }
        return chain.proceed(request)
    }
}
