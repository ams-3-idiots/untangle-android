package com.untangle.core.network

/**
 * Refresh seam for the shared OkHttp stack: the internal
 * [com.untangle.core.network.interceptor.TokenAuthenticator] calls [refresh] on a 401 to obtain
 * a fresh access token and retry once. Kept **non-suspend**: OkHttp's `Authenticator` runs
 * synchronously **off the main thread**, so blocking (refresh network call, mutex) is allowed.
 * `:core:network` binds **no default** — `feature:login` always provides the real refresher.
 */
fun interface TokenRefresher {
    /**
     * @param staleAccessToken the Bearer that produced the 401 (may be null).
     * @return a fresh access token to retry with, or null to give up (session
     *  already cleared → force re-login).
     */
    fun refresh(staleAccessToken: String?): String?
}
