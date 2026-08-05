package com.untangle.feature.login.data.repository

import com.untangle.core.analytics.AnalyticsHelper
import com.untangle.core.analytics.SessionRecorder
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
 * 토큰 변이의 유일한 지점. DI 순환이 없는 이유 — core:network가 `dagger.Lazy<Call.Factory>`로
 * Retrofit을 만들어, 이 refresher를 필요로 하는 OkHttp `Authenticator`는 첫 요청에서야 생성된다.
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
    /** 주입 지점이 아니다(바인딩 없음). 파라미터인 이유는 테스트가 수집 시점을 제어해야 해서다. */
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
        // 첫 방출=콜드스타트 하이드레이션, 이후 방출=외부 clear(설정 로그아웃 등).
        scope.launch {
            var firstEmission = true
            prefs.session.collect { stored ->
                // debug 우회는 첫 방출이 비었을 때만(로그인 화면 깜빡임 방지). 무장 해제는 비었든
                // 아니든 첫 방출 직후 — "첫 빈 방출" 기준이면 세션 있는 콜드스타트에서 무장이 남아
                // 로그아웃 순간 조용히 재로그인한다.
                val attemptBypass = firstEmission && stored == null
                firstEmission = false
                if (attemptBypass) {
                    val session = runCatchingCancellable { autoLogin.attempt() }.getOrNull()
                    if (session != null) {
                        // persist()가 DataStore에 써 여기로 재방출된다.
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

    suspend fun devLogin(): Boolean {
        val dto = devLoginSeam.attempt() ?: return false
        persist(dto, METHOD_DEV)
        return true
    }

    suspend fun logout() {
        val rt = store.refreshToken()
        if (rt != null) runCatchingCancellable { remote.logout(RefreshRequestDto(rt)) }
        store.set(null)
        prefs.clear()
        // 재로그인=재온보딩 — user prefs(이름·온보딩)도 세션과 함께 비운다.
        userPrefs.clear()
    }

    /**
     * `TokenAuthenticator`가 메인 밖에서 호출하므로 블로킹이 허용된다. [runBlocking]+[Mutex]=
     * single-flight로 동시 401을 합치고, 다른 스레드가 이미 회전시켰으면(current != stale) 네트워크
     * 없이 그 토큰을 재사용한다. 실패(refresh 재사용·만료=탈취)는 세션을 비우고 null → 강제 재로그인.
     */
    override fun refresh(staleAccessToken: String?): String? = runBlocking {
        mutex.withLock {
            val current = store.accessToken()
            if (current != null && current != staleAccessToken) return@withLock current
            val rt = store.refreshToken() ?: return@withLock forceLogout()
            // 취소는 실패가 아니다 — 삼키면 forceLogout()으로 접혀 정상 사용자가 쫓겨난다.
            runCatchingCancellable { remote.refresh(RefreshRequestDto(rt)) }.fold(
                onSuccess = { dto ->
                    persist(dto, method = null)
                    store.accessToken()
                },
                onFailure = { forceLogout() },
            )
        }
    }

    /**
     * **메모리 먼저**, 그다음 영속 사본 — 로그인 직후 요청이 stale 토큰을 읽으면 안 된다.
     *
     * [method] = 세션을 만든 진입점(`login_completed` wire 값), **null이면 로그인이 아니다** —
     * 401 rotation도 여기를 지나므로 무조건 찍으면 로그인 수가 부풀려진다(기본값 없음).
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
        store.set(session)
        prefs.update(session)
        // 이벤트보다 먼저 — 그래야 login_completed부터 user id가 붙는다.
        syncAnalyticsIdentity(session)
        if (method != null) {
            analytics.logEvent(EVENT_LOGIN_COMPLETED, mapOf(PARAM_METHOD to method))
        }
    }

    /**
     * **로그아웃 네 경로**(설정 수동·온보딩 뒤로가기·[logout]·[forceLogout])가 전부 세션 스토어를
     * 비우고 그 방출이 여기로 오므로 이 `setUserId(null)` 하나가 넷을 덮는다 — 경로별 중복 배선 금지.
     * 세션은 있는데 식별자가 없으면(dev `test-login`) 아무것도 하지 않는다: 지우면 "익명"이
     * "로그아웃"과 구분되지 않는다.
     */
    private fun syncAnalyticsIdentity(session: StoredSession?) {
        if (session == null) {
            analytics.setUserId(null)
            sessionRecorder.setUserId(null)
        } else {
            analyticsUserId(session.userId)?.let { id ->
                analytics.setUserId(id)
                sessionRecorder.setUserId(id)
            }
        }
    }

    private suspend fun forceLogout(): String? {
        store.set(null)
        prefs.clear()
        userPrefs.clear()
        return null
    }

    private fun nowSec(): Long = System.currentTimeMillis() / 1000

    private fun deviceInfo(): String =
        "Android ${android.os.Build.VERSION.RELEASE} / ${android.os.Build.MODEL}"
}

private const val EVENT_LOGIN_COMPLETED = "login_completed"
private const val PARAM_METHOD = "method"

/** release에서 나올 수 있는 유일한 값 — dev·auto는 debug 전용 seam이다. */
private const val METHOD_GOOGLE = "google"

private const val METHOD_DEV = "dev"

private const val METHOD_AUTO = "auto"

