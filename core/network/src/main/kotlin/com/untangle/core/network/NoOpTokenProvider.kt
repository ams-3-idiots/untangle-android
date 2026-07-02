package com.untangle.core.network

import javax.inject.Inject

/**
 * Default [TokenProvider] bound in the Hilt graph so the shared OkHttp stack is
 * satisfiable today. Always returns `null` (unauthenticated), so the Auth
 * interceptor attaches no `Authorization` header.
 *
 * Replace by overriding the [TokenProvider] binding when a real auth source
 * (e.g. app-level session store) becomes available.
 */
internal class NoOpTokenProvider @Inject constructor() : TokenProvider {
    override fun token(): String? = null
}
