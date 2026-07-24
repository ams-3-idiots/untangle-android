package com.untangle.core.network

/**
 * Auth seam for the shared OkHttp stack. The internal Auth interceptor calls [token] on every
 * request and attaches `Authorization: Bearer <token>` when non-null; `null` sends the request
 * unauthenticated. Kept **non-suspend** so a synchronous OkHttp `Interceptor` can read it
 * without `runBlocking`.
 *
 * `:core:network` binds **no default** — `feature:login` always provides the real binding
 * (alongside [TokenRefresher]); the full Hilt graph is validated in the app.
 */
fun interface TokenProvider {
    fun token(): String?
}
