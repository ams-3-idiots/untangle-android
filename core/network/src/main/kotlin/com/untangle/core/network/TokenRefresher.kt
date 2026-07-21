package com.untangle.core.network

/**
 * Refresh seam for the shared OkHttp stack.
 *
 * The internal [com.untangle.core.network.interceptor.TokenAuthenticator] calls
 * [refresh] when the server answers `401 Unauthorized`, to obtain a fresh access
 * token and retry the failed request once. Kept **non-suspend** on purpose:
 * OkHttp's `Authenticator` runs synchronously **off the main thread** on the
 * networking dispatcher, so blocking (a real token refresh network call, mutex,
 * etc.) is allowed here.
 *
 * `:core:network` binds **no default** — `feature:login` always provides the real
 * refresher (alongside the real [TokenProvider]) once login exists.
 */
fun interface TokenRefresher {
    /**
     * Called by the internal Authenticator OFF the main thread (blocking allowed).
     *
     * @param staleAccessToken the Bearer that produced the 401 (may be null).
     * @return a fresh access token to retry with, or null to give up (session
     *  already cleared → force re-login).
     */
    fun refresh(staleAccessToken: String?): String?
}
