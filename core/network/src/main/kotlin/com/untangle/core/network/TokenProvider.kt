package com.untangle.core.network

/**
 * Auth seam for the shared OkHttp stack.
 *
 * The internal Auth interceptor calls [token] on every request and, when the
 * value is non-null, attaches `Authorization: Bearer <token>`. Kept **non-suspend**
 * on purpose so it can be read inside a synchronous OkHttp `Interceptor` without
 * `runBlocking`.
 *
 * Binding is split by build type (core:analytics `@Binds` precedent): **release** binds
 * the internal no-op default ([NoOpTokenProvider], returns `null` → unauthenticated),
 * while **debug** binds `DebugTokenProvider`, which bootstraps a `TEST_KEY` test-login
 * session so authenticated endpoints can be exercised during development. A real auth
 * source (refresh / token rotation) is tracked in #113; consumers override the binding
 * once it lands.
 */
fun interface TokenProvider {
    fun token(): String?
}
