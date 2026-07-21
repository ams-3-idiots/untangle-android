package com.untangle.core.network

/**
 * Auth seam for the shared OkHttp stack.
 *
 * The internal Auth interceptor calls [token] on every request and, when the
 * value is non-null, attaches `Authorization: Bearer <token>`. Kept **non-suspend**
 * on purpose so it can be read inside a synchronous OkHttp `Interceptor` without
 * `runBlocking`. Returning `null` sends the request unauthenticated (e.g. logged out).
 *
 * `:core:network` binds **no default** — `feature:login` always provides the real
 * binding (alongside [TokenRefresher]), since login is a mandatory gate. This supersedes
 * the build-type `TEST_KEY` test-login bootstrap that stood in before real auth existed
 * (#120 → #113). The full Hilt graph is validated in the `@HiltAndroidApp` app, which
 * includes `feature:login`; this module compiles fine as a library without the binding.
 */
fun interface TokenProvider {
    fun token(): String?
}
