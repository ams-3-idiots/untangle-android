package com.untangle.feature.login.data.repository

import com.untangle.core.datastore.session.SessionPreferencesDataSource
import com.untangle.core.datastore.session.StoredSession
import com.untangle.core.datastore.user.UserPreferencesDataSource
import com.untangle.core.network.TokenRefresher
import com.untangle.feature.login.data.remote.datasource.LoginRemoteDataSource
import com.untangle.feature.login.data.remote.dto.LoginRequestDto
import com.untangle.feature.login.data.remote.dto.RefreshRequestDto
import com.untangle.feature.login.data.remote.dto.TokenResponseDto
import com.untangle.feature.login.domain.model.LoginProvider
import com.untangle.feature.login.domain.model.LoginState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.StateFlow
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
 * `@Singleton`; bound to [TokenRefresher] by `LoginNetworkModule`. There is no DI cycle despite
 * this depending on the network stack: core:network builds its `Retrofit` with a
 * `dagger.Lazy<Call.Factory>`, so the OkHttp `Authenticator` (which needs this refresher) is only
 * created on the first request — long after this singleton is constructed.
 */
@Singleton
internal class SessionManager @Inject constructor(
    private val store: InMemorySessionStore,
    private val prefs: SessionPreferencesDataSource,
    private val userPrefs: UserPreferencesDataSource,
    private val remote: LoginRemoteDataSource,
    private val autoLogin: StartupAutoLogin,
    private val devLoginSeam: DevLogin,
) : TokenRefresher {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val mutex = Mutex()

    init {
        // DataStore is the source of truth: observe it so the in-memory snapshot (and the gate's
        // loginState) always mirror it. The first emission does cold-start hydration
        // (Loading → Authenticated/Unauthenticated); later emissions react to EXTERNAL clears — e.g.
        // logout from feature:settings clears the shared session store, which flips the gate to login.
        scope.launch {
            var firstEmission = true
            prefs.session.collect { stored ->
                // Debug-only bypass: only when the process's FIRST emission (cold-start hydration)
                // is empty, try to obtain a session before publishing Unauthenticated — otherwise
                // the gate would flash the login screen while the request is in flight. No-op
                // (immediate null) in release and with the flag off. Disarmed on the first emission
                // REGARDLESS of emptiness: a later external clear (logout) must reach the login
                // screen, not silently log back in — the old `first empty emission` guard stayed
                // armed when cold start already had a session and misfired on logout (#129).
                val attemptBypass = firstEmission && stored == null
                firstEmission = false
                if (attemptBypass) {
                    val session = runCatching { autoLogin.attempt() }.getOrNull()
                    if (session != null) {
                        // persist() writes memory first, then DataStore — which re-emits here.
                        runCatching { persist(session) }.onSuccess { return@collect }
                    }
                }
                store.set(stored)
            }
        }
    }

    /** The gate signal, delegated to the in-memory store (recomputed on every mutation). */
    val loginState: StateFlow<LoginState> get() = store.loginState

    /** Exchanges a Google idToken for a session and persists it. Throws on backend/transport failure. */
    suspend fun login(idToken: String) {
        val dto = remote.login(
            LoginRequestDto(
                provider = LoginProvider.GOOGLE.wire,
                idToken = idToken,
                deviceInfo = deviceInfo(),
            ),
        )
        persist(dto)
    }

    /**
     * Whether this build offers the manual dev sign-in entry point ([DevLogin] — debug convenience).
     * Always `false` in release, where the login screen therefore renders no dev button.
     */
    val isDevLoginAvailable: Boolean get() = devLoginSeam.isAvailable

    /**
     * Manual dev sign-in (debug only): asks the [DevLogin] seam for a session and persists it here,
     * keeping this class the single point of token mutation. `false` = unavailable or the attempt
     * degraded (the seam never throws; [persist] still can, on an empty token response).
     */
    suspend fun devLogin(): Boolean {
        val dto = devLoginSeam.attempt() ?: return false
        persist(dto)
        return true
    }

    /** Best-effort remote revoke, then always clear local (→ gate returns to login). */
    suspend fun logout() {
        val rt = store.refreshToken()
        if (rt != null) runCatching { remote.logout(RefreshRequestDto(rt)) }
        store.set(null)
        prefs.clear()
        // 다른 계정 재로그인 대비 — 이름·AI 동의 user prefs도 세션과 함께 초기화(#129).
        userPrefs.clear()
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
        // 강제 로그아웃도 수동과 동일하게 user prefs(이름·AI 동의)까지 초기화(#129).
        userPrefs.clear()
        return null
    }

    private fun nowSec(): Long = System.currentTimeMillis() / 1000

    private fun deviceInfo(): String =
        "Android ${android.os.Build.VERSION.RELEASE} / ${android.os.Build.MODEL}"
}
