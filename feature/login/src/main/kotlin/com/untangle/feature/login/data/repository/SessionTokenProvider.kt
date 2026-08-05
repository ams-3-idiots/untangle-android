package com.untangle.feature.login.data.repository

import com.untangle.core.network.TokenProvider
import javax.inject.Inject

/** 요청마다 동기로 불린다 — null이면 그 요청은 미인증으로 나간다. */
internal class SessionTokenProvider @Inject constructor(
    private val store: InMemorySessionStore,
) : TokenProvider {
    override fun token(): String? = store.accessToken()
}
