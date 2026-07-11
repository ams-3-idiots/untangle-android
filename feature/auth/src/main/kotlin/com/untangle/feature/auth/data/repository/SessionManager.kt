package com.untangle.feature.auth.data.repository

import com.untangle.core.datastore.session.SessionPreferencesDataSource
import com.untangle.core.datastore.session.StoredSession
import com.untangle.core.network.TokenRefresher
import com.untangle.feature.auth.data.remote.datasource.AuthRemoteDataSource
import com.untangle.feature.auth.data.remote.dto.LoginRequestDto
import com.untangle.feature.auth.data.remote.dto.RefreshRequestDto
import com.untangle.feature.auth.data.remote.dto.TokenResponseDto
import com.untangle.feature.auth.domain.model.AuthProvider
import com.untangle.feature.auth.domain.model.AuthState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Owns ALL token lifecycle — the **single source of token mutation**. Login persists a session,
 * logout clears it, and [refresh] (the core:network [TokenRefresher] seam) handles reactive 401s
 * with single-flight rotation. Both the in-memory snapshot ([InMemorySessionStore]) and the
 * persisted copy ([SessionPreferencesDataSource]) are written here, memory first.
 *
 * `@Singleton`; bound to [TokenRefresher] by `AuthNetworkModule`. There is no DI cycle despite
 * this depending on the network stack: core:network builds its `Retrofit` with a
 * `dagger.Lazy<Call.Factory>`, so the OkHttp `Authenticator` (which needs this refresher) is only
 * created on the first request — long after this singleton is constructed.
 */
@Singleton
internal class SessionManager @Inject constructor(
    private val store: InMemorySessionStore,
    private val prefs: SessionPreferencesDataSource,
    private val remote: AuthRemoteDataSource,
) : TokenRefresher {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val mutex = Mutex()

    init {
        // Cold-start hydration: Loading → Authenticated/Unauthenticated from the persisted session.
        scope.launch { store.set(prefs.session.first()) }
    }

    /** The gate signal, delegated to the in-memory store (recomputed on every mutation). */
    val authState: StateFlow<AuthState> get() = store.authState

    /** Exchanges a Google idToken for a session and persists it. Throws on backend/transport failure. */
    suspend fun login(idToken: String) {
        val dto = remote.login(
            LoginRequestDto(
                provider = AuthProvider.GOOGLE.wire,
                idToken = idToken,
                deviceInfo = deviceInfo(),
            ),
        )
        persist(dto)
    }

    /** Best-effort remote revoke, then always clear local (→ gate returns to login). */
    suspend fun logout() {
        val rt = store.refreshToken()
        if (rt != null) runCatching { remote.logout(RefreshRequestDto(rt)) }
        store.set(null)
        prefs.clear()
    }

    /**
     * Reactive 401 handler (core:network [TokenRefresher]). Called by the internal
     * `TokenAuthenticator` **off the main thread** (blocking allowed) — [runBlocking] + [Mutex]
     * make it single-flight: concurrent 401s coalesce, and if another thread already rotated the
     * token (current != stale) we reuse it with no network call. A rotation replaces BOTH tokens;
     * a failure (401 reuse/expired = theft) clears the session and returns null → force re-login.
     */
    override fun refresh(staleAccessToken: String?): String? = runBlocking {
        mutex.withLock {
            val current = store.accessToken()
            if (current != null && current != staleAccessToken) return@withLock current
            val rt = store.refreshToken() ?: return@withLock forceLogout()
            runCatching { remote.refresh(RefreshRequestDto(rt)) }.fold(
                onSuccess = { dto ->
                    persist(dto) // rotation persisted (both tokens replaced)
                    store.accessToken()
                },
                onFailure = { forceLogout() },
            )
        }
    }

    /**
     * Builds a [StoredSession] from a token response and commits it — **memory first** (so a
     * request never reads a stale token after login), then the persisted copy. Guards null tokens.
     */
    private suspend fun persist(dto: TokenResponseDto) {
        val accessToken = dto.accessToken
        val refreshToken = dto.refreshToken
        if (accessToken.isNullOrBlank() || refreshToken.isNullOrBlank()) {
            throw IllegalStateException("empty token")
        }
        val session = StoredSession(
            accessToken = accessToken,
            refreshToken = refreshToken,
            expiresAtEpochSec = nowSec() + (dto.expiresInSeconds ?: 0),
        )
        store.set(session) // memory first
        prefs.update(session)
    }

    /** Clears both copies and returns null (refresh gives up → re-login). */
    private suspend fun forceLogout(): String? {
        store.set(null)
        prefs.clear()
        return null
    }

    private fun nowSec(): Long = System.currentTimeMillis() / 1000

    private fun deviceInfo(): String =
        "Android ${android.os.Build.VERSION.RELEASE} / ${android.os.Build.MODEL}"
}
