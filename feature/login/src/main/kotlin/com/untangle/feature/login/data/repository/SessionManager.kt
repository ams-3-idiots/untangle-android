package com.untangle.feature.login.data.repository

import com.untangle.core.analytics.AnalyticsHelper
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
 * Owns ALL token lifecycle — the **single source of token mutation**: login persists a session,
 * logout clears it, [refresh] (the core:network [TokenRefresher] seam) handles reactive 401s.
 * Both the in-memory snapshot ([InMemorySessionStore]) and the persisted copy
 * ([SessionPreferencesDataSource]) are written here, memory first. 정본: feature/login/CLAUDE.md.
 * No DI cycle: core:network builds `Retrofit` around a `dagger.Lazy<Call.Factory>`, so the OkHttp
 * `Authenticator` (which needs this refresher) is only created on the first request.
 */
@Singleton
internal class SessionManager @Inject constructor(
    private val store: InMemorySessionStore,
    private val prefs: SessionPreferencesDataSource,
    private val userPrefs: UserPreferencesDataSource,
    private val remote: LoginRemoteDataSource,
    private val autoLogin: StartupAutoLogin,
    private val devLoginSeam: DevLogin,
    private val analytics: AnalyticsHelper,
) : TokenRefresher {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val mutex = Mutex()

    init {
        // DataStore is the source of truth — the in-memory snapshot mirrors it. First emission =
        // cold-start hydration; later emissions reflect EXTERNAL clears (e.g. settings logout).
        scope.launch {
            var firstEmission = true
            prefs.session.collect { stored ->
                // Debug-only bypass: only when the FIRST emission is empty, try to obtain a session
                // before publishing Unauthenticated (no login-screen flash). Disarmed after the
                // first emission REGARDLESS of emptiness — a first-EMPTY-emission guard would stay
                // armed when cold start already has a session and silently re-login on logout.
                val attemptBypass = firstEmission && stored == null
                firstEmission = false
                if (attemptBypass) {
                    val session = runCatching { autoLogin.attempt() }.getOrNull()
                    if (session != null) {
                        // persist() writes memory first, then DataStore — which re-emits here.
                        runCatching { persist(session, METHOD_AUTO) }.onSuccess { return@collect }
                    }
                }
                store.set(stored)
            }
        }
    }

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
        persist(dto, METHOD_GOOGLE)
    }

    val isDevLoginAvailable: Boolean get() = devLoginSeam.isAvailable

    /**
     * Persists the [DevLogin] seam's session here — this class stays the single point of token
     * mutation. `false` = seam unavailable/degraded (it never throws; [persist] still can).
     */
    suspend fun devLogin(): Boolean {
        val dto = devLoginSeam.attempt() ?: return false
        persist(dto, METHOD_DEV)
        return true
    }

    /** Best-effort remote revoke, then always clear local (→ gate returns to login). */
    suspend fun logout() {
        val rt = store.refreshToken()
        if (rt != null) runCatching { remote.logout(RefreshRequestDto(rt)) }
        store.set(null)
        prefs.clear()
        // 다른 계정 재로그인 대비 — user prefs(이름·온보딩)도 세션과 함께 초기화.
        userPrefs.clear()
    }

    /**
     * Reactive 401 handler (core:network [TokenRefresher]), called by `TokenAuthenticator` off the
     * main thread (blocking allowed). [runBlocking] + [Mutex] = single-flight: concurrent 401s
     * coalesce; if another thread already rotated (current != stale) that token is reused with no
     * network call. A rotation replaces BOTH tokens; a failure (401 reuse/expired = theft) clears
     * the session and returns null → force re-login.
     */
    override fun refresh(staleAccessToken: String?): String? = runBlocking {
        mutex.withLock {
            val current = store.accessToken()
            if (current != null && current != staleAccessToken) return@withLock current
            val rt = store.refreshToken() ?: return@withLock forceLogout()
            runCatching { remote.refresh(RefreshRequestDto(rt)) }.fold(
                onSuccess = { dto ->
                    // rotation persisted (both tokens replaced) — 로그인이 아니라 교체라 method=null.
                    persist(dto, method = null)
                    store.accessToken()
                },
                onFailure = { forceLogout() },
            )
        }
    }

    /**
     * Commits a token response — **memory first** (a request must never read a stale token right
     * after login), then the persisted copy. Guards null/blank tokens.
     *
     * [method] = 세션을 만든 진입점(`login_completed`의 wire 값), **null이면 로그인이 아니다** —
     * 401 rotation도 여기를 지나므로 무조건 찍으면 로그인 수가 부풀려진다. 새 호출부는 둘 중
     * 하나를 명시적으로 골라야 한다(기본값 없음).
     */
    private suspend fun persist(dto: TokenResponseDto, method: String?) {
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
        // 두 사본이 다 커밋된 뒤에만 — 여기까지 오지 못한 세션은 로그인이 아니다.
        if (method != null) {
            analytics.logEvent(EVENT_LOGIN_COMPLETED, mapOf(PARAM_METHOD to method))
        }
    }

    /** Clears both copies and returns null (refresh gives up → re-login). */
    private suspend fun forceLogout(): String? {
        store.set(null)
        prefs.clear()
        // 강제 로그아웃도 수동과 동일하게 user prefs까지 초기화.
        userPrefs.clear()
        return null
    }

    private fun nowSec(): Long = System.currentTimeMillis() / 1000

    private fun deviceInfo(): String =
        "Android ${android.os.Build.VERSION.RELEASE} / ${android.os.Build.MODEL}"
}

private const val EVENT_LOGIN_COMPLETED = "login_completed"
private const val PARAM_METHOD = "method"

/** 실 Google 로그인 — release에서 나올 수 있는 유일한 값. */
private const val METHOD_GOOGLE = "google"

/** 로그인 화면의 dev 버튼. debug 전용 seam이라 이 값은 내부 기기에서만 나온다. */
private const val METHOD_DEV = "dev"

/** 콜드스타트 자동 우회(사용자 행위 없음). debug 전용 seam. */
private const val METHOD_AUTO = "auto"

