package com.untangle.core.auth.impl

import com.untangle.core.analytics.event.api.AnalyticsHelper
import com.untangle.core.analytics.replay.api.SessionRecorder
import com.untangle.core.auth.api.AuthState
import com.untangle.core.auth.api.AuthTokens
import com.untangle.core.auth.api.StartupAuthBootstrap
import com.untangle.core.auth.api.TokenManager
import com.untangle.core.auth.impl.remote.AuthRemoteDataSource
import com.untangle.core.auth.impl.remote.RefreshRequestDto
import com.untangle.core.common.result.runCatchingCancellable
import com.untangle.core.datastore.user.StoredSession
import com.untangle.core.datastore.user.UserPreferencesDataSource
import com.untangle.core.network.TokenRefresher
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
 * 토큰 변이의 **유일한 지점**(메모리 스냅샷 → 저장 사본 순). 정본: core/auth/CLAUDE.md.
 *
 * DI 순환이 없는 이유는 core:network가 `dagger.Lazy<Call.Factory>` 둘레로 Retrofit을 만들어,
 * 이 refresher를 쓰는 OkHttp `Authenticator`가 첫 요청에서야 생성되기 때문.
 */
@Singleton
internal class TokenManagerImpl internal constructor(
    private val cache: TokenMemoryCache,
    private val prefs: UserPreferencesDataSource,
    private val remote: AuthRemoteDataSource,
    private val bootstrap: StartupAuthBootstrap,
    private val analytics: AnalyticsHelper,
    private val sessionRecorder: SessionRecorder,
    /** 테스트가 수집 시점을 제어하려고 뚫은 seam — 바인딩은 없고 Dagger는 아래 생성자로만 들어온다. */
    scope: CoroutineScope,
) : TokenManager, TokenRefresher {

    @Inject
    constructor(
        cache: TokenMemoryCache,
        prefs: UserPreferencesDataSource,
        remote: AuthRemoteDataSource,
        bootstrap: StartupAuthBootstrap,
        analytics: AnalyticsHelper,
        sessionRecorder: SessionRecorder,
    ) : this(
        cache = cache,
        prefs = prefs,
        remote = remote,
        bootstrap = bootstrap,
        analytics = analytics,
        sessionRecorder = sessionRecorder,
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
    )

    private val mutex = Mutex()

    init {
        // 첫 방출 = 콜드스타트 하이드레이션, 이후 방출 = 외부 clear(설정 로그아웃 등).
        scope.launch {
            var firstEmission = true
            prefs.session.collect { stored ->
                // 무장 해제는 비었든 아니든 첫 방출 뒤 — "첫 빈 방출" 기준이면 세션이 있는
                // 콜드스타트에서 무장한 채 남아 로그아웃 직후 조용히 재로그인한다.
                val attemptBootstrap = firstEmission && stored == null
                firstEmission = false
                if (attemptBootstrap) {
                    val tokens = runCatchingCancellable { bootstrap.attempt() }.getOrNull()
                    if (tokens != null) {
                        // persist()가 DataStore를 쓰면 여기로 다시 방출된다 — 아래를 건너뛴다.
                        runCatchingCancellable { persist(tokens) }
                            .onSuccess { return@collect }
                    }
                }
                cache.set(stored?.toTokens())
                syncAnalyticsIdentity(stored?.userId)
            }
        }
    }

    override val authState: StateFlow<AuthState> get() = cache.authState

    override suspend fun persist(tokens: AuthTokens) {
        require(tokens.accessToken.isNotBlank() && tokens.refreshToken.isNotBlank()) {
            "empty token"
        }
        val session = StoredSession(
            accessToken = tokens.accessToken,
            refreshToken = tokens.refreshToken,
            // 부재는 "모른다"이지 "없다"가 아니다 — 그대로 덮으면 첫 갱신에서 식별자가 사라진다.
            userId = tokens.userId ?: cache.userId(),
        )
        cache.set(session.toTokens())
        prefs.updateSession(session)
        syncAnalyticsIdentity(session.userId)
    }

    /**
     * 반응형 401 처리(core:network [TokenRefresher]) — `TokenAuthenticator`가 메인 밖에서 부르므로
     * [runBlocking]이 허용된다. [Mutex]로 single-flight: 동시 401은 합쳐지고, 다른 스레드가 이미
     * 회전시켰으면(current != stale) 네트워크 없이 그 토큰을 재사용한다. 실패(만료·재사용=탈취)는
     * 세션을 비우고 null을 돌려 재로그인시킨다.
     */
    override fun refresh(staleAccessToken: String?): String? = runBlocking {
        mutex.withLock {
            val current = cache.accessToken()
            if (current != null && current != staleAccessToken) return@withLock current
            val refreshToken = cache.refreshToken() ?: return@withLock forceLogout()
            // 취소는 실패가 아니다 — 삼키면 forceLogout()으로 접혀 정상 사용자가 쫓겨난다.
            runCatchingCancellable { remote.refresh(RefreshRequestDto(refreshToken)) }.fold(
                onSuccess = { dto ->
                    val access = dto.accessToken
                    val refresh = dto.refreshToken
                    if (access.isNullOrBlank() || refresh.isNullOrBlank()) {
                        // persist()의 require를 여기서 앞당겨 판정한다 — 던지면 OkHttp
                        // `Authenticator` 안에서 터져 요청이 인증 실패가 아니라 크래시가 된다.
                        forceLogout()
                    } else {
                        persist(AuthTokens(accessToken = access, refreshToken = refresh))
                        cache.accessToken()
                    }
                },
                onFailure = { forceLogout() },
            )
        }
    }

    /**
     * 계정 수명을 공유하는 키를 통째로 비운다 — 다른 계정 재로그인 대비로 이름·온보딩 상태도 함께
     * 사라진다(재로그인 = 재온보딩).
     */
    private suspend fun forceLogout(): String? {
        cache.set(null)
        prefs.clear()
        return null
    }

    /**
     * **로그아웃 모든 경로**(설정 수동·온보딩 이탈·강제)가 저장소를 비우고 그 방출이 여기로 오므로,
     * 이 한 지점이 전부를 덮는다(경로별 중복 배선 금지). 이벤트와 리플레이에 같은 값을 같은 시점에
     * 넣어야 조인이 선다.
     */
    private fun syncAnalyticsIdentity(userId: String?) {
        analytics.setUserId(userId)
        analytics.setUserProperty(PROP_APP_USER_ID, userId)
        sessionRecorder.setUserId(userId)
    }
}

private fun StoredSession.toTokens() = AuthTokens(
    accessToken = accessToken,
    refreshToken = refreshToken,
    userId = userId,
)

/**
 * `setUserId`와 같은 값을 user property로 한 번 더 싣는다 — GA4 표준 리포트는 `user_id`를 측정기준
 * 으로 노출하지 않아 이것 없이는 콘솔에서 사용자 단위로 쪼갤 수 없다. 이름이 `user_id`가 **아닌**
 * 이유는 GA4 예약 이름이라 SDK가 거부하기 때문(`AnalyticsParams`는 예약 접두사만 검사한다).
 */
private const val PROP_APP_USER_ID = "app_user_id"
