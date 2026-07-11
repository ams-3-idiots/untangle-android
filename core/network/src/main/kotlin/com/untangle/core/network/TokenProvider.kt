package com.untangle.core.network

/**
 * Auth seam for the shared OkHttp stack.
 *
 * The internal Auth interceptor calls [token] on every request and, when the
 * value is non-null, attaches `Authorization: Bearer <token>`. Kept **non-suspend**
 * on purpose so it can be read inside a synchronous OkHttp `Interceptor` without
 * `runBlocking`. Returning `null` sends the request unauthenticated (e.g. logged out).
 *
 * `:core:network` binds **no default** — `feature:auth` always provides the real
 * binding (alongside [TokenRefresher]) once login exists. The full Hilt graph is
 * validated in the `@HiltAndroidApp` app, which includes `feature:auth`; this
 * module compiles fine as a library without the binding.
 */
fun interface TokenProvider {
    fun token(): String?
}
