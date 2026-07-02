package com.untangle.core.network.interceptor

import okhttp3.Interceptor
import okhttp3.Response

/**
 * Attaches headers common to every request against the Untangle backend.
 * Internal to `:core:network` — installed on the shared OkHttp stack.
 */
internal class HeaderInterceptor : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request().newBuilder()
            .header("Accept", "application/json")
            .build()
        return chain.proceed(request)
    }
}
