package com.untangle.core.auth

import android.util.Log
import com.untangle.core.analytics.event.api.AnalyticsHelper
import com.untangle.core.analytics.replay.api.SessionRecorder
import com.untangle.core.auth.remote.AuthRemoteDataSource
import com.untangle.core.auth.remote.RefreshRequestDto
import com.untangle.core.common.result.runCatchingCancellable
import com.untangle.core.datastore.user.StoredSession
import com.untangle.core.datastore.user.UserPreferencesDataSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 토큰 수명주기의 **유일한 소유자**이자 토큰 변이의 **유일한 지점**(메모리 스냅샷 → 저장 사본 순).
 * 정본: core/auth/CLAUDE.md.
 *
 * 구현이 하나뿐이고 buildType 변형도 없어 인터페이스를 두지 않는다 — core:analytics의 api/impl
 * 분리는 벤더 교체(Firebase↔Stub)가 근거였고 여기엔 그 축이 없다.
 *
 * DI 순환이 없는 이유는 core:network가 `dagger.Lazy<Call.Factory>` 둘레로 Retrofit을 만들어,
 * 이 refresher를 쓰는 OkHttp `Authenticator`가 첫 요청에서야 생성되기 때문.
 */
@Singleton
class TokenManager internal constructor(
    private val cache: TokenMemoryCache,
    private val prefs: UserPreferencesDataSource,
    private val remote: AuthRemoteDataSource,
    private val bootstrap: StartupAuthBootstrap,
    private val analytics: AnalyticsHelper,
    private val sessionRecorder: SessionRecorder,
    /** 테스트가 수집 시점을 제어하려고 뚫은 seam — 바인딩은 없고 Dagger는 아래 생성자로만 들어온다. */
    scope: CoroutineScope,
) {

    // 생성자 파라미터가 internal이라 함께 internal — Hilt 팩토리는 같은 모듈에서 생성된다.
    @Inject
    internal constructor(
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

    private val scope = scope
    private val started = AtomicBoolean(false)

    /**
     * 콜드스타트 하이드레이션을 시작한다 — **컴포지션 루트가 부른다**(`MainActivityViewModel.init`).
     * 생성자에서 관찰을 걸면 "누가 이 싱글턴을 먼저 주입하느냐"에 하이드레이션 시점이 달리고,
     * 아무도 주입하지 않으면 아예 돌지 않는다.
     *
     * 두 번째 호출부터는 무시된다 — 중복 수집은 방출마다 캐시를 두 번 쓴다.
     */
    fun start() {
        if (!started.compareAndSet(false, true)) return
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

    val authState: StateFlow<AuthState> get() = cache.authState

    /**
     * 토큰을 발급받은 쪽(로그인 교환·debug 지름길)이 부르는 유일한 커밋 지점. **메모리 먼저,
     * 그다음 저장 사본** — 로그인 직후 나가는 요청이 낡은 토큰을 읽으면 안 된다.
     *
     * @throws IllegalArgumentException 토큰이 비었을 때. 빈 토큰을 세션으로 커밋하면 게이트는
     *   인증됐다고 판단하는데 모든 요청이 401을 받는다.
     */
    suspend fun persist(tokens: AuthTokens) {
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
     * 사용자 로그아웃: 서버 세션을 폐기하고 계정 수명을 공유하는 로컬 키를 전부 비운다.
     * **언제** 로그아웃할지는 설정 화면이 정하고 **어떻게**는 여기가 안다 — 폐기가 refresh 토큰을
     * 본문에 실어야 하는데 그 토큰은 이 모듈 밖으로 나가지 않기 때문이다.
     *
     * **순서가 계약**이다: 로컬을 먼저 비우면 무엇을 폐기할지 알 수 없다. 반대로 **폐기 실패가
     * 로그아웃을 막아서는 안 된다** — 서버에 닿지 못했다고 로그인 상태로 남기면 오프라인에서
     * 로그아웃을 할 수 없다.
     *
     * [NonCancellable] 안이라 삼킬 외부 취소가 없어 `runCatching`이 맞다(clear가 인증 게이트를
     * 뒤집어 호출자 스코프를 걷어내는 것이 이 블록을 쓰는 이유다). 폐기의 상한은
     * [withTimeoutOrNull]이 쥐고, 그 타임아웃은 자기 자식만 취소하므로 뒤의 clear에 닿지 않는다.
     */
    suspend fun signOut() = withContext(NonCancellable) {
        val refreshToken = cache.refreshToken()
        if (refreshToken != null) {
            runCatching {
                withTimeoutOrNull(REVOKE_TIMEOUT_MS) { remote.logout(RefreshRequestDto(refreshToken)) }
            }.onFailure { Log.w(TAG, "sign-out: server revoke failed (${it.javaClass.simpleName})") }
        }
        cache.set(null)
        prefs.clear()
    }

    /**
     * 반응형 401 처리 — OkHttp `Authenticator`가 메인 밖에서 부르므로 [runBlocking]이 허용된다. [Mutex]로 single-flight: 동시 401은 합쳐지고, 다른 스레드가 이미
     * 회전시켰으면(current != stale) 네트워크 없이 그 토큰을 재사용한다. 실패(만료·재사용=탈취)는
     * 세션을 비우고 null을 돌려 재로그인시킨다.
     */
    internal fun refreshBlocking(staleAccessToken: String?): String? = runBlocking {
        mutex.withLock {
            val current = cache.token()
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
                        cache.token()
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

/** 느린 왕복이 로그아웃 화면 전환을 붙잡지 않게 하는 상한 — 폐기는 어차피 best-effort다. */
private const val REVOKE_TIMEOUT_MS = 3_000L

private const val TAG = "UntangleAuth"

/**
 * `setUserId`와 같은 값을 user property로 한 번 더 싣는다 — GA4 표준 리포트는 `user_id`를 측정기준
 * 으로 노출하지 않아 이것 없이는 콘솔에서 사용자 단위로 쪼갤 수 없다. 이름이 `user_id`가 **아닌**
 * 이유는 GA4 예약 이름이라 SDK가 거부하기 때문(`AnalyticsParams`는 예약 접두사만 검사한다).
 */
private const val PROP_APP_USER_ID = "app_user_id"
