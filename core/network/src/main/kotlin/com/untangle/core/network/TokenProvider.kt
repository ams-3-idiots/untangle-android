package com.untangle.core.network

/**
 * Auth seam for the shared OkHttp stack.
 *
 * The internal Auth interceptor calls [token] on every request and, when the
 * value is non-null, attaches `Authorization: Bearer <token>`. Kept **non-suspend**
 * on purpose so it can be read inside a synchronous OkHttp `Interceptor` without
 * `runBlocking`.
 *
 * `:core:network` binds an internal no-op default (returns `null` → unauthenticated).
 * The app (or a feature) overrides this binding once a real auth source exists.
 */
fun interface TokenProvider {
    fun token(): String?
}
