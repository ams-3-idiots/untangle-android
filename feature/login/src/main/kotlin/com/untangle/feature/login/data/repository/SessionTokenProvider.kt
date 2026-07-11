package com.untangle.feature.login.data.repository

import com.untangle.core.network.TokenProvider
import javax.inject.Inject

/**
 * The real [TokenProvider] binding core:network needs — reads the current access token
 * synchronously from the in-memory session snapshot (the auth interceptor calls this on every
 * request; returning null sends it unauthenticated).
 */
internal class SessionTokenProvider @Inject constructor(
    private val store: InMemorySessionStore,
) : TokenProvider {
    override fun token(): String? = store.accessToken()
}
