package com.untangle.core.auth

import android.os.Build
import com.untangle.core.auth.local.AuthTokenStore
import com.untangle.core.auth.remote.AuthRemoteDataSource
import com.untangle.core.auth.remote.GuestRequestDto
import com.untangle.core.auth.remote.RefreshRequestDto
import com.untangle.core.cache.CacheCleaner
import com.untangle.core.cache.StoreRecovery
import com.untangle.core.common.result.runCatchingCancellable
import com.untangle.core.network.error.HttpResponseException
import kotlinx.coroutines.CoroutineDispatcher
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
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.IOException
import java.util.concurrent.atomic.AtomicLong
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
    private val recovery: StoreRecovery,
    /** 테스트가 수집 시점을 제어하려고 뚫은 seam — 바인딩은 없고 Dagger는 아래 생성자로만 들어온다. */
    scope: CoroutineScope,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {

    // 생성자 파라미터가 internal이라 함께 internal — Hilt 팩토리는 같은 모듈에서 생성된다.
    @Inject
    internal constructor(
        cache: TokenMemoryCache,
        store: AuthTokenStore,
        remote: AuthRemoteDataSource,
        cleaners: Set<@JvmSuppressWildcards CacheCleaner>,
        recovery: StoreRecovery,
    ) : this(
        cache = cache,
        store = store,
        remote = remote,
        cleaners = cleaners,
        recovery = recovery,
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
    )

    private val mutex = Mutex()

    private val scope = scope
    private val started = AtomicBoolean(false)
    private val sessionVersion = AtomicLong(0)
    private var initialized = false
    private var cleanupPending = false
    private var tokenClearPending = false
    private var accountDeletionConfirmed = false

    // 아직 파일에 쓰지 못한 세션 — 파일에 남은 옛 refresh 토큰은 서버가 이미 폐기해, 다음 콜드스타트의
    // 갱신이 재사용으로 거절된다. 비교는 참조 동등이다(같은 값의 새 커밋도 다른 커밋).
    private val pending = AtomicReference<AuthTokens?>(null)

    /** 초기 읽기만 수행한다. 이후 토큰 변이는 이 클래스가 직접 메모리와 파일에 반영한다. */
    fun start() {
        if (!started.compareAndSet(false, true)) return
        scope.launch {
            while (true) {
                try {
                    mutex.withLock { initializeLocked() }
                    return@launch
                } catch (_: SessionCleanupException) {
                    return@launch
                } catch (_: IOException) {
                    delay(READ_RETRY_DELAY_MS)
                }
            }
        }
    }

    private suspend fun initializeLocked() {
        if (initialized) return
        if (withContext(ioDispatcher) { recovery.hasPendingSessionCleanup() }) {
            initialized = true
            cleanupPending = true
            tokenClearPending = true
            try {
                finishCleanupLocked()
            } finally {
                cache.set(null)
            }
            return
        }
        val tokens = store.session.first()
        initialized = true
        if (tokens == null) {
            cleanupPending = true
            try {
                finishCleanupLocked()
            } finally {
                cache.set(null)
            }
        } else {
            cache.set(tokens)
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

    /** 저장된 세션과 로컬 삭제 완료를 확인한 뒤에만 새 게스트를 발급한다. */
    suspend fun ensureGuestSession(): Result<Boolean> = mutex.withLock {
        runCatchingCancellable {
            initializeLocked()
            if (cleanupPending) finishCleanupLocked()
            if (cache.refreshToken() != null) return@runCatchingCancellable false
            val dto = remote.guest(GuestRequestDto(deviceInfo = DEVICE_INFO))
            val access = dto.accessToken
            val refresh = dto.refreshToken
            check(!access.isNullOrBlank() && !refresh.isNullOrBlank()) { "empty token" }
            save(admitLocked(AuthTokens(accessToken = access, refreshToken = refresh, userId = dto.userId)))
            true
        }
    }

    /** 메모리 커밋 뒤 파일 쓰기는 잠금을 놓고 실행해 세션 폐기가 지연 쓰기를 무효화할 수 있게 한다. */
    suspend fun persist(tokens: AuthTokens) {
        require(tokens.accessToken.isNotBlank() && tokens.refreshToken.isNotBlank()) { "empty token" }
        val version = sessionVersion.get()
        val session = mutex.withLock {
            check(version == sessionVersion.get()) { "session changed before commit" }
            initializeLocked()
            if (cleanupPending) finishCleanupLocked()
            admitLocked(tokens)
        }
        save(session)
    }

    private fun admitLocked(tokens: AuthTokens): AuthTokens {
        val session = tokens.copy(userId = tokens.userId ?: cache.userId())
        pending.set(session)
        cache.set(session)
        return session
    }

    private suspend fun save(session: AuthTokens) {
        try {
            withContext(NonCancellable) { store.write(session) { pending.get() === session } }
            pending.compareAndSet(session, null)
        } catch (_: IOException) {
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

    /** accountDeleted는 서버 계정 삭제가 성공한 호출자만 true로 전달한다. */
    suspend fun forgetSession(accountDeleted: Boolean = false) = withContext(NonCancellable) {
        mutex.withLock {
            accountDeletionConfirmed = accountDeletionConfirmed || accountDeleted
            forgetLocked()
        }
    }

    /** 서버 계정 삭제가 확인된 미완료 정리만 재시도한다. 그 외에는 정리하지 않고 false를 반환한다. */
    suspend fun retryDeletedAccountCleanup(): Boolean = withContext(NonCancellable) {
        mutex.withLock {
            if (!cleanupPending || !accountDeletionConfirmed) return@withLock false
            finishCleanupLocked()
            true
        }
    }

    private suspend fun forgetLocked() = withContext(NonCancellable) {
        pending.set(null)
        initialized = true
        cleanupPending = true
        tokenClearPending = true
        finishCleanupLocked()
    }

    private suspend fun finishCleanupLocked() = withContext(NonCancellable) {
        sessionVersion.incrementAndGet()
        try {
            withContext(ioDispatcher) { recovery.beginSessionCleanup() }
            if (tokenClearPending) {
                store.clear()
                tokenClearPending = false
            }
            if (cache.authState.value != AuthState.Loading) cache.set(null)
            clearCaches()
            withContext(ioDispatcher) { recovery.completeSessionCleanup() }
            cleanupPending = false
            accountDeletionConfirmed = false
        } catch (error: Exception) {
            throw if (error is SessionCleanupException) error else SessionCleanupException(error)
        } finally {
            // 삭제 중 들어와 대기한 persist도 삭제 전 세션을 다시 커밋할 수 없다.
            sessionVersion.incrementAndGet()
        }
    }

    private suspend fun clearCaches() {
        val results = coroutineScope {
            cleaners.map { cleaner -> async(ioDispatcher) { runCatching { cleaner.clear() } } }.awaitAll()
        }
        val failures = results.mapNotNull { it.exceptionOrNull() }
        if (failures.isNotEmpty()) {
            throw SessionCleanupException(failures.first()).apply {
                failures.drop(1).forEach(::addSuppressed)
            }
        }
    }

    /**
     * 반응형 401 처리 — OkHttp `Authenticator`가 메인 밖에서 부르므로 [runBlocking]이 허용된다. [Mutex]로 single-flight: 동시 401은 합쳐지고, 다른 스레드가 이미
     * 회전시켰으면(current != stale) 네트워크 없이 그 토큰을 재사용한다. 실패(만료·재사용=탈취)는
     * 세션을 비우고 null을 돌려 재로그인시킨다.
     */
    internal fun refreshBlocking(staleAccessToken: String?): String? = runBlocking {
        mutex.withLock {
            if (cleanupPending) return@withLock forceLogout()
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
                        save(admitLocked(AuthTokens(accessToken = access, refreshToken = refresh)))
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
     * 미완료 정리와 세션이 모두 없으면 저장소를 지우지 않는다 — 미인증 요청의 401만으로
     * 새 삭제를 시작하면 계정 상태만 사라진다.
     */
    private suspend fun forceLogout(): String? {
        if (cleanupPending || cache.refreshToken() != null) {
            try {
                if (cleanupPending) finishCleanupLocked() else forgetLocked()
            } catch (_: SessionCleanupException) {
                // 인증 요청은 실패로 끝내고, 로컬 삭제는 다음 인증 또는 시작 요청에서 재시도한다.
            }
        }
        return null
    }

}

internal class SessionCleanupException(cause: Throwable) : IllegalStateException("Session cleanup failed", cause)

// feature:login dev `TestLoginImpl`과 같은 포맷이어야 서버 세션 목록에서 한 기기로 읽힌다.
private val DEVICE_INFO = "Android ${Build.VERSION.RELEASE} / ${Build.MODEL}"
