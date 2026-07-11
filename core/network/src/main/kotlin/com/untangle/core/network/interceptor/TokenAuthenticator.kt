package com.untangle.core.network.interceptor

import com.untangle.core.network.AUTH_SKIP_HEADER
import com.untangle.core.network.TokenRefresher
import okhttp3.Authenticator
import okhttp3.Request
import okhttp3.Response
import okhttp3.Route

/**
 * Reactive 401 handler for the shared OkHttp stack.
 *
 * OkHttp invokes [authenticate] when a request comes back `401 Unauthorized`.
 * It delegates to the [TokenRefresher] seam (blocking is fine — the Authenticator
 * runs off the main thread) and, on success, retries the original request with the
 * fresh bearer. Internal to `:core:network`.
 *
 * Two guards prevent infinite recursion / retry storms:
 *  - requests to the auth endpoints themselves carry [AUTH_SKIP_HEADER] → never
 *    refreshed (refreshing a failed refresh would recurse forever);
 *  - a single retry only: if this response already has a prior response, give up.
 *
 * A null return from either the sentinel/retry guards or the refresher means "stop
 * retrying" — OkHttp then surfaces the 401 to the caller, and a null from the
 * refresher specifically signals the session was cleared → force re-login.
 */
internal class TokenAuthenticator(
    private val refresher: TokenRefresher,
) : Authenticator {
    override fun authenticate(route: Route?, response: Response): Request? {
        // Never refresh the auth endpoints themselves (they carry the sentinel) →
        // avoid infinite recursion.
        if (response.request.header(AUTH_SKIP_HEADER) != null) return null
        // Give up after a single retry.
        if (responseCount(response) >= 2) return null

        val stale = response.request.header("Authorization")
            ?.removePrefix("Bearer ")
            ?.trim()
        val fresh = refresher.refresh(stale) ?: return null // null → give up (session cleared)

        return response.request.newBuilder()
            .header("Authorization", "Bearer $fresh")
            .build()
    }

    private fun responseCount(response: Response): Int {
        var count = 1
        var prior = response.priorResponse
        while (prior != null) {
            count++
            prior = prior.priorResponse
        }
        return count
    }
}
