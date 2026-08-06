package com.untangle.feature.login.data.repository

import com.untangle.core.analytics.event.api.AnalyticsHelper
import com.untangle.core.analytics.replay.api.SessionRecorder
import com.untangle.core.common.result.runCatchingCancellable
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
internal class SessionManager internal constructor(
    private val store: InMemorySessionStore,
    private val prefs: SessionPreferencesDataSource,
    private val userPrefs: UserPreferencesDataSource,
    private val remote: LoginRemoteDataSource,
    private val autoLogin: StartupAutoLogin,
    private val devLoginSeam: DevLogin,
    private val analytics: AnalyticsHelper,
    private val sessionRecorder: SessionRecorder,
    /**
     * 하이드레이션 수집이 도는 스코프. **주입 지점이 아니다**(바인딩 없음) — Dagger는 아래 8-arg
     * 생성자로만 들어오고 그쪽이 프로세스 수명 스코프를 만든다. 파라미터인 이유는 테스트가
     * 수집 시점을 제어해야 하기 때문이다.
     */
    scope: CoroutineScope,
) : TokenRefresher {

    @Inject
    constructor(
        store: InMemorySessionStore,
        prefs: SessionPreferencesDataSource,
        userPrefs: UserPreferencesDataSource,
        remote: LoginRemoteDataSource,
        autoLogin: StartupAutoLogin,
        devLoginSeam: DevLogin,
        analytics: AnalyticsHelper,
        sessionRecorder: SessionRecorder,
    ) : this(
        store = store,
        prefs = prefs,
        userPrefs = userPrefs,
        remote = remote,
        autoLogin = autoLogin,
        devLoginSeam = devLoginSeam,
        analytics = analytics,
        sessionRecorder = sessionRecorder,
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
    )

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
                    val session = runCatchingCancellable { autoLogin.attempt() }.getOrNull()
                    if (session != null) {
                        // persist() writes memory first, then DataStore — which re-emits here.
                        runCatchingCancellable { persist(session, METHOD_AUTO) }
                            .onSuccess { return@collect }
                    }
                }
                store.set(stored)
                syncAnalyticsIdentity(stored)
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
     * mutation. `false` = seam unavailable/degraded (the seam swallows its own failures; [persist]
     * and cancellation still throw).
     */
    suspend fun devLogin(): Boolean {
        val dto = devLoginSeam.attempt() ?: return false
        persist(dto, METHOD_DEV)
        return true
    }

    /** Best-effort remote revoke, then always clear local (→ gate returns to login). */
    suspend fun logout() {
        val rt = store.refreshToken()
        if (rt != null) runCatchingCancellable { remote.logout(RefreshRequestDto(rt)) }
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
            // 취소는 실패가 아니다 — 삼키면 forceLogout()으로 접혀 정상 사용자가 쫓겨난다.
            runCatchingCancellable { remote.refresh(RefreshRequestDto(rt)) }.fold(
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
            userId = carriedUserId(dto.userId, store.userId()),
        )
        store.set(session) // memory first
        prefs.update(session)
        // 이벤트보다 먼저 — 그래야 login_completed부터 user id가 붙는다. rotation도 지나지만
        // 같은 사용자의 같은 값이라 멱등(별도 분기 불필요).
        syncAnalyticsIdentity(session)
        // 두 사본이 다 커밋된 뒤에만 — 여기까지 오지 못한 세션은 로그인이 아니다.
        if (method != null) {
            analytics.logEvent(EVENT_LOGIN_COMPLETED, mapOf(PARAM_METHOD to method))
        }
    }

    /**
     * 세션 스냅샷 하나가 계측 신원의 유일한 신호. **로그아웃 네 경로**(설정 수동·온보딩 뒤로가기·
     * `logout()`·[forceLogout])는 전부 세션 스토어를 비우고 그 방출이 여기로 오므로, 이 지점의
     * `setUserId(null)` 하나가 넷을 모두 덮는다 — 경로별 중복 배선 금지.
     *
     * 식별자는 **저장된 서버 userId 하나**([analyticsUserId]) — 로그인·rotation·콜드스타트·
     * 로그아웃 네 지점이 모두 이 함수를 지나므로 값이 갈릴 수 없다.
     *
     * 세션은 있는데 저장된 식별자가 없으면(dev `test-login` 세션) **아무것도 하지 않는다**:
     * 여기서 지우면 "익명"이 "로그아웃"과 구분되지 않는다.
     *
     * 이벤트와 세션 리플레이에 **같은 값을 같은 시점에** 넣는다 — 둘을 나중에 조인하는 유일한
     * 키라, 한쪽만 갱신되는 경로가 생기면 그 세션은 조인에서 빠진다.
     */
    private fun syncAnalyticsIdentity(session: StoredSession?) {
        if (session == null) {
            analytics.setUserId(null)
            analytics.setUserProperty(PROP_APP_USER_ID, null)
            sessionRecorder.setUserId(null)
        } else {
            analyticsUserId(session.userId)?.let { id ->
                analytics.setUserId(id)
                analytics.setUserProperty(PROP_APP_USER_ID, id)
                sessionRecorder.setUserId(id)
            }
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

/**
 * `setUserId`와 **같은 값을 user property로 한 번 더** 싣는다. GA4 표준 리포트는 `user_id`를
 * 측정기준으로 노출하지 않아(User Explorer·BigQuery 전용) 이 property 없이는 콘솔에서 사용자
 * 단위로 쪼갤 수 없다.
 *
 * 이름이 `user_id`가 **아닌** 이유: 그쪽은 GA4 예약 user property 이름이라 SDK가 거부한다.
 * `AnalyticsParams`는 예약 **접두사**만 검사하므로 이 실수를 걸러내지 못한다 — 이름 선택이
 * 유일한 방어선이다.
 */
private const val PROP_APP_USER_ID = "app_user_id"

/** 실 Google 로그인 — release에서 나올 수 있는 유일한 값. */
private const val METHOD_GOOGLE = "google"

/** 로그인 화면의 dev 버튼. debug 전용 seam이라 이 값은 내부 기기에서만 나온다. */
private const val METHOD_DEV = "dev"

/** 콜드스타트 자동 우회(사용자 행위 없음). debug 전용 seam. */
private const val METHOD_AUTO = "auto"

