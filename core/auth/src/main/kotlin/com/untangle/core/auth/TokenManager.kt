package com.untangle.core.auth

import android.os.Build
import com.untangle.core.auth.local.AuthTokenStore
import com.untangle.core.auth.remote.AuthRemoteDataSource
import com.untangle.core.auth.remote.GuestRequestDto
import com.untangle.core.auth.remote.RefreshRequestDto
import com.untangle.core.cache.CacheCleaner
import com.untangle.core.common.result.runCatchingCancellable
import com.untangle.core.network.error.HttpResponseException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.retryWhen
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import javax.inject.Inject
import javax.inject.Singleton

private const val READ_RETRY_DELAY_MS = 500L
private const val WRITE_RETRY_DELAY_MS = 5_000L

/**
 * 토큰 수명주기의 **유일한 소유자**이자 토큰 변이의 **유일한 지점**(메모리 스냅샷 → 토큰 파일 순).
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
    private val store: AuthTokenStore,
    private val remote: AuthRemoteDataSource,
    private val cleaners: Set<CacheCleaner>,
    /** 테스트가 수집 시점을 제어하려고 뚫은 seam — 바인딩은 없고 Dagger는 아래 생성자로만 들어온다. */
    scope: CoroutineScope,
) {

    // 생성자 파라미터가 internal이라 함께 internal — Hilt 팩토리는 같은 모듈에서 생성된다.
    @Inject
    internal constructor(
        cache: TokenMemoryCache,
        store: AuthTokenStore,
        remote: AuthRemoteDataSource,
        cleaners: Set<@JvmSuppressWildcards CacheCleaner>,
    ) : this(
        cache = cache,
        store = store,
        remote = remote,
        cleaners = cleaners,
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
    )

    private val mutex = Mutex()

    private val scope = scope
    private val started = AtomicBoolean(false)

    // 아직 파일에 쓰지 못한 세션 — 파일에 남은 옛 refresh 토큰은 서버가 이미 폐기해, 다음 콜드스타트의
    // 갱신이 재사용으로 거절된다. 비교는 참조 동등이다(같은 값의 새 커밋도 다른 커밋).
    private val pending = AtomicReference<AuthTokens?>(null)

    /**
     * 콜드스타트 하이드레이션을 시작한다 — **컴포지션 루트가 부른다**(`MainActivityViewModel.init`).
     * 생성자에서 관찰을 걸면 "누가 이 싱글턴을 먼저 주입하느냐"에 하이드레이션 시점이 달리고,
     * 아무도 주입하지 않으면 아예 돌지 않는다.
     *
     * 두 번째 호출부터는 무시된다 — 중복 수집은 방출마다 캐시를 두 번 쓴다.
     *
     * 첫 방출이 세션 없음이면 등록된 저장소를 모두 비운 뒤에 `cache.set`한다 — 그동안 `Loading`이라
     * 로그인 화면이 지우다 만 데이터를 보지 않는다(core/auth/CLAUDE.md).
     */
    fun start() {
        if (!started.compareAndSet(false, true)) return
        // 첫 방출 = 콜드스타트 하이드레이션, 이후 방출 = persist·forgetSession의 쓰기.
        scope.launch {
            var hydrated = false
            store.session
                .retryWhen { cause, _ ->
                    (cause is IOException).also { if (it) delay(READ_RETRY_DELAY_MS) }
                }
                .collect { tokens ->
                    if (!hydrated) {
                        hydrated = true
                        if (tokens?.refreshToken.isNullOrBlank()) {
                            clearCaches()
                            // 지우는 사이 커밋된 세션을 낡은 첫 방출(null)로 덮지 않는다.
                            if (cache.refreshToken() != null) return@collect
                        }
                    }
                    cache.set(tokens)
                }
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
     * 실패 분류와 사용자 문구는 `feature:login`이 맡는다.
     *
     * **갱신과 같은 [mutex]를 쓴다.** 서버 발급은 멱등하지 않아 두 번 부르면 계정이 둘
     * 생긴다. 같은 락이라야 "저장된 토큰 검사"와 "발급"이 한 임계 구역으로 묶이고, 발급·갱신이
     * 한 줄로 직렬화된다. 락을 따로 두면 그 원자성이 깨진다.
     *
     * **검사가 락 안에 있어야 한다** — 밖이면 두 호출이 동시에 "없음"을 읽고 둘 다 발급을 보낸다.
     *
     * [persist]는 mutex를 잡지 않으므로 락 안에서 불러도 재진입이 아니다.
     */
    suspend fun ensureGuestSession(): Result<Boolean> = mutex.withLock {
        // 커밋 전에 실패하면 아무것도 남지 않아 다음 호출이 그대로 재시도한다.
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
     * 되어 서버에 쌓인 이전 대화에 닿지 못하므로, 캐시가 비면 **토큰 파일까지** 확인한다.
     *
     * 캐시를 먼저 보는 것은 순서가 아니라 정확성이다 — 방금 커밋한 세션은 파일의 방출보다
     * 스냅샷에 먼저 선다.
     *
     * 파일 읽기에 [start]의 재시도를 걸지 않는다 — [mutex]를 쥔 채 기다리면 같은 락을 잡는
     * [refreshBlocking]의 `runBlocking`(OkHttp 스레드)까지 막힌다.
     */
    private suspend fun hasSession(): Boolean =
        cache.refreshToken() != null || store.session.first() != null

    /**
     * 토큰을 발급받은 쪽(로그인 교환·debug 지름길)이 부르는 유일한 커밋 지점. **메모리 먼저,
     * 그다음 토큰 파일** — 로그인 직후 나가는 요청이 낡은 토큰을 읽으면 안 된다.
     *
     * 파일 쓰기가 `IOException`으로 실패해도 던지지 않고 백그라운드에서 재시도한다 — 호출자는 저장
     * 공간을 고칠 수 없고, 갱신 경로에서 던지면 회전된 새 토큰을 쥔 요청이 실패한다.
     *
     * @throws IllegalArgumentException 토큰이 비었을 때. 빈 토큰을 세션으로 커밋하면 인증 상태는
     *   인증됐다고 판단하는데 모든 요청이 401을 받는다.
     */
    suspend fun persist(tokens: AuthTokens) {
        require(tokens.accessToken.isNotBlank() && tokens.refreshToken.isNotBlank()) {
            "empty token"
        }
        // 부재는 "모른다"이지 "없다"가 아니다 — 서버가 필드를 빠뜨린 응답 하나에 계측 신원이 사라진다.
        val session = tokens.copy(userId = tokens.userId ?: cache.userId())
        cache.set(session)
        pending.set(session)
        try {
            // cache.set의 인증 상태 전환으로 호출자 스코프가 걷혀도 쓰기가 재시도 없이 끊기지 않게 한다.
            // onlyIf: pending.set과 큐 진입 사이에 낀 forgetSession의 clear를 이 세션이 덮지 않는다.
            withContext(NonCancellable) { store.write(session) { pending.get() === session } }
            pending.compareAndSet(session, null)
        } catch (e: IOException) {
            retryWrite(session)
        }
    }

    private fun retryWrite(session: AuthTokens) {
        scope.launch {
            while (pending.get() === session) {
                delay(WRITE_RETRY_DELAY_MS)
                try {
                    store.write(session) { pending.get() === session }
                    pending.compareAndSet(session, null)
                } catch (e: IOException) {}
            }
        }
    }

    /**
     * 서버 세션을 폐기하지 **않고** 로컬만 비운다 — 계정 삭제처럼 폐기할 세션이 서버에 이미 없는
     * 경우다. 캐시를 직접 비우지 않고 이 지점을 지나야 인메모리 스냅샷과 토큰 파일이 갈리지 않는다.
     *
     * **토큰 파일이 먼저다**(커밋의 역순): 뒤집으면 `store.clear()`가 던져도 캐시는 이미 비어
     * 소비자가 **세션 정리가 성공한 것처럼 반응하는데**, 파일엔 토큰이 남아 다음 콜드스타트가
     * 그 세션을 되살린다. 이 순서라면 실패가 인증 상태로 드러난다.
     *
     * clear가 인증 상태를 바꿔 호출자 스코프를 걷어낼 수 있으므로 [NonCancellable] 안에서 돈다 —
     * 취소 가능한 자리면 자기가 유발한 전환에 자신이 잘린다. 등록된 삭제도 그 안이다.
     *
     * **등록된 저장소는 인증 상태를 바꾼 뒤에 지우고, 다 지운 뒤에 돌아온다** — 앞에서 지우면 쓰기 직전에
     * 인증 상태를 보는 저장소가 지우는 중임을 모르고 다시 쓴다. 다 지운 뒤에 돌아와야 [forceLogout]이
     * 갱신 [mutex]를 쥔 채 지워, 같은 락의 게스트 발급이 이전 계정의 데이터가 사라진 뒤에 시작된다.
     */
    suspend fun forgetSession() = withContext(NonCancellable) {
        // 대기 중인 재시도가 비워진 파일에 옛 세션을 되살리지 못하도록 clear보다 먼저 무효화한다.
        pending.set(null)
        store.clear()
        cache.set(null)
        clearCaches()
    }

    // 예외를 잡지 않는다 — 실패를 삼키는 것은 각 구현의 계약이다([CacheCleaner]).
    private suspend fun clearCaches() {
        coroutineScope { cleaners.map { cleaner -> async { cleaner.clear() } }.awaitAll() }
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
                // 서버가 이 토큰을 거절한 것만 세션 파기다. 오프라인·5xx는 토큰이 멀쩡한데 닿지
                // 못한 것이라 비우면 안 된다 — 게스트에는 재로그인이 없어 복구가 곧 **새 계정**이고,
                // 그 순간 서버에 쌓인 대화와 계측 신원이 영구히 끊긴다.
                onFailure = { error -> if (error.isSessionRejected()) forceLogout() else null },
            )
        }
    }

    /**
     * 서버가 refresh 토큰 자체를 거절했는가. 401·403만 해당한다 — 그 둘이 "이 토큰으로는 다시
     * 발급하지 않는다"는 뜻이고, 나머지(429·5xx·전송 실패)는 토큰의 유효성에 대해 아무 말도 하지
     * 않는다. 넓게 잡으면 네트워크가 잠깐 끊긴 사용자가 계정을 잃는다.
     */
    private fun Throwable.isSessionRejected(): Boolean =
        this is HttpResponseException && (rawCode == 401 || rawCode == 403)

    /**
     * 갱신이 거절됐을 때의 강제 로그아웃 — 토큰이 사라진다(재발급 = 새 계정 = 서버 기록 단절).
     *
     * **세션이 애초에 없었으면 아무것도 지우지 않는다.** 미인증 요청도 401을 받고, 그 401이 여기까지
     * 오면(예: 로그인 교환 자체의 401) 지울 세션은 없는데 계정 상태만 날아간다.
     */
    private suspend fun forceLogout(): String? {
        if (cache.refreshToken() != null) forgetSession()
        return null
    }

}

// feature:login dev `TestLoginImpl`과 같은 포맷이어야 서버 세션 목록에서 한 기기로 읽힌다.
private val DEVICE_INFO = "Android ${Build.VERSION.RELEASE} / ${Build.MODEL}"
