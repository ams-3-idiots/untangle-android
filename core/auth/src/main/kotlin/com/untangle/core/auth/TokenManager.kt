package com.untangle.core.auth

import android.util.Log
import com.untangle.core.auth.remote.AuthRemoteDataSource
import com.untangle.core.auth.remote.GuestRequestDto
import com.untangle.core.auth.remote.RefreshRequestDto
import com.untangle.core.common.device.DEVICE_INFO
import com.untangle.core.common.result.runCatchingCancellable
import com.untangle.core.datastore.user.StoredSession
import com.untangle.core.datastore.user.UserPreferencesDataSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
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
    /** 테스트가 수집 시점을 제어하려고 뚫은 seam — 바인딩은 없고 Dagger는 아래 생성자로만 들어온다. */
    scope: CoroutineScope,
) {

    // 생성자 파라미터가 internal이라 함께 internal — Hilt 팩토리는 같은 모듈에서 생성된다.
    @Inject
    internal constructor(
        cache: TokenMemoryCache,
        prefs: UserPreferencesDataSource,
        remote: AuthRemoteDataSource,
    ) : this(
        cache = cache,
        prefs = prefs,
        remote = remote,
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
            prefs.session.collect { stored -> cache.set(stored?.toTokens()) }
        }
    }

    val authState: StateFlow<AuthState> get() = cache.authState

    /**
     * 계측 신원의 정본 — 세션이 바뀌는 **모든** 경로(로그인·회전·하이드레이션·로그아웃 네 갈래)가
     * 여기로 수렴하므로 이것만 관찰하면 GA4·리플레이 신원이 갈리지 않는다.
     *
     * 이 모듈이 직접 `setUserId`를 부르지 않는 이유: 그러면 토큰만 아는 모듈이 계측 벤더를 알게
     * 된다. **값만 노출하고 배선은 컴포지션 루트가 한다.**
     */
    val userId: StateFlow<String?> get() = cache.userId

    /**
     * 저장된 세션이 없을 때만 익명 세션을 발급한다. `true`는 발급해 커밋했다는 뜻이고, `false`는
     * 이미 세션이 있어 부르지 않았다는 뜻이다. 실패는 던져진 예외를 그대로 실어 보낸다 —
     * 사용자 문구로의 번역은 `feature:login`의 Repository 한 곳이 맡는다.
     *
     * **갱신·로그아웃과 같은 [mutex]를 쓴다.** 서버 발급은 멱등하지 않아 두 번 부르면 계정이 둘
     * 생긴다. 같은 락이라야 "저장된 토큰 검사"와 "발급"이 한 임계 구역으로 묶이고, 발급·갱신·
     * 로그아웃이 한 줄로 직렬화된다. 락을 따로 두면 그 원자성이 깨진다.
     *
     * **검사가 락 안에 있어야 한다** — 밖이면 두 호출이 동시에 "없음"을 읽고 둘 다 발급을 보낸다.
     *
     * [persist]는 mutex를 잡지 않으므로 락 안에서 불러도 재진입이 아니다.
     */
    suspend fun ensureGuestSession(): Result<Boolean> = mutex.withLock {
        // 커밋 전에 실패하면 아무것도 남지 않아 다음 호출이 그대로 재시도한다. 저장 사본 읽기가
        // 던져도 여기서 실패로 접힌다 — 세션 유무를 모르는 채로 발급하지 않는다.
        runCatchingCancellable {
            if (hasSession()) return@runCatchingCancellable false
            val dto = remote.guest(GuestRequestDto(deviceInfo = DEVICE_INFO))
            val access = dto.accessToken
            val refresh = dto.refreshToken
            check(!access.isNullOrBlank() && !refresh.isNullOrBlank()) { "empty token" }
            persist(AuthTokens(accessToken = access, refreshToken = refresh, userId = dto.userId))
            true
        }
    }

    /**
     * **캐시가 비었다고 세션이 없는 것이 아니다** — [start]의 하이드레이션이 첫 방출을 내기 전에는
     * 이미 로그인한 사용자도 스냅샷이 비어 있다. 그 창에서 발급하면 그 사용자는 조용히 새 계정이
     * 되어 서버에 쌓인 이전 대화에 닿지 못하므로, 캐시가 비면 **저장 사본까지** 확인한다.
     *
     * 캐시를 먼저 보는 것은 순서가 아니라 정확성이다 — 방금 커밋한 세션은 저장 사본의 방출보다
     * 스냅샷에 먼저 선다.
     */
    private suspend fun hasSession(): Boolean =
        cache.refreshToken() != null || prefs.session.first() != null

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
            // 부재는 "모른다"이지 "없다"가 아니다 — 그대로 덮으면 test-login 경로에서 식별자가 사라진다.
            userId = tokens.userId ?: cache.userId(),
        )
        cache.set(session.toTokens())
        prefs.updateSession(session)
    }

    /**
     * 사용자 로그아웃: 로컬을 비우고 **그 뒤에** 서버 세션을 폐기한다.
     * **언제** 로그아웃할지는 화면이 정하고 **어떻게**는 여기가 안다 — 폐기가 refresh 토큰을 본문에
     * 실어야 하는데 그 토큰은 이 모듈 밖으로 나가지 않기 때문이다.
     *
     * **로컬이 먼저다.** 폐기를 기다렸다 비우면 사용자가 로그아웃을 누른 뒤 네트워크 왕복이 끝날
     * 때까지 화면이 그대로 서 있다(실측). 그래서 토큰을 붙잡아 두고 — 비우고 나면 무엇을 폐기할지
     * 알 수 없다 — 비운 다음 뒤에서 따라 보낸다. 프로세스가 곧바로 죽으면 폐기가 유실되고 서버
     * 세션은 만료까지 남는다: 되돌릴 수 없는 로컬 상태를 네트워크에 걸지 않는 대가다.
     *
     * **[mutex] 안에서 읽고 비운다** — 밖이면 폐기가 도는 사이 401 회전이 끼어들어 새 refresh
     * 토큰을 발급받고, 우리는 이미 소비된 옛 토큰으로 폐기를 보내 **방금 생긴 세션이 서버에 그대로
     * 살아남는다**.
     */
    suspend fun signOut() {
        val refreshToken = mutex.withLock {
            val token = cache.refreshToken()
            forgetSession()
            token
        }
        if (refreshToken != null) {
            scope.launch {
                runCatching { remote.logout(RefreshRequestDto(refreshToken)) }
                    .onFailure { Log.w(TAG, "sign-out: server revoke failed (${it.javaClass.simpleName})") }
            }
        }
    }

    /**
     * 서버 세션을 폐기하지 **않고** 로컬만 비운다 — 계정 삭제처럼 폐기할 세션이 서버에 이미 없는
     * 경우다. 캐시를 직접 비우지 않고 이 지점을 지나야 인메모리 스냅샷과 영속 사본이 갈리지 않는다.
     *
     * **영속 사본이 먼저다**(커밋의 역순): 뒤집으면 `prefs.clear()`가 던져도 캐시는 이미 비어 게이트가
     * 로그인 화면으로 넘어가 **로그아웃이 성공한 것처럼 보이는데**, 파일엔 토큰이 남아 다음 콜드스타트가
     * 그 세션을 되살린다. 이 순서라면 실패가 인증 상태로 드러난다.
     *
     * clear가 인증 게이트를 뒤집어 호출자 스코프를 걷어내므로 [NonCancellable] 안에서 돈다 —
     * 취소 가능한 자리면 자기가 유발한 전환에 자신이 잘린다.
     */
    suspend fun forgetSession() = withContext(NonCancellable) {
        prefs.clear()
        cache.set(null)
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
                        persist(AuthTokens(accessToken = access, refreshToken = refresh, userId = dto.userId))
                        cache.token()
                    }
                },
                onFailure = { forceLogout() },
            )
        }
    }

    /**
     * 갱신이 거절됐을 때의 강제 로그아웃 — 계정 수명을 공유하는 키가 통째로 사라진다(재로그인 =
     * 재온보딩).
     *
     * **세션이 애초에 없었으면 아무것도 지우지 않는다.** 미인증 요청도 401을 받고, 그 401이 여기까지
     * 오면(예: 로그인 교환 자체의 401) 지울 세션은 없는데 이름·온보딩 상태만 날아간다.
     */
    private suspend fun forceLogout(): String? {
        if (cache.refreshToken() != null) forgetSession()
        return null
    }

}

private fun StoredSession.toTokens() = AuthTokens(
    accessToken = accessToken,
    refreshToken = refreshToken,
    userId = userId,
)

private const val TAG = "UntangleAuth"
