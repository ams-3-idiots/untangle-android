package com.untangle.core.auth

import com.google.common.truth.Truth.assertThat
import com.untangle.core.auth.local.AuthTokenStore
import com.untangle.core.auth.remote.AuthRemoteDataSource
import com.untangle.core.auth.remote.GuestRequestDto
import com.untangle.core.auth.remote.RefreshRequestDto
import com.untangle.core.auth.remote.TokenResponseDto
import com.untangle.core.cache.CacheCleaner
import com.untangle.core.network.error.HttpResponseException
import com.untangle.core.network.error.HttpResponseStatus
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.plus
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.Before
import org.junit.Test
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.cancellation.CancellationException

@OptIn(ExperimentalCoroutinesApi::class)
class TokenManagerTest {

    private val cache = TokenMemoryCache()
    private val store: AuthTokenStore = mockk(relaxed = true)
    private val remote: AuthRemoteDataSource = mockk()

    /** 시작 상태는 이 값을 세팅해서 만든다 — 콜드스타트 = 하이드레이션 첫 방출. */
    private val persisted = MutableStateFlow<AuthTokens?>(null)

    /** true인 동안 `write`가 저장 공간 부족처럼 `IOException`을 던진다. */
    private var diskFull = false

    @Before
    fun setUp() {
        every { store.session } returns persisted
        // onlyIf는 실제 DataStore처럼 쓰기 안에서 평가한다 — 재시도가 clear·새 커밋을 못 덮는 것이 그 위치에 달렸다.
        coEvery { store.write(any(), any()) } answers {
            if (diskFull) throw IOException("disk full")
            if (secondArg<() -> Boolean>()()) persisted.value = firstArg()
        }
        coEvery { store.clear() } answers { persisted.value = null }
    }

    private fun TestScope.tokenManager(
        cleaners: Set<CacheCleaner> = emptySet(),
        preparers: Set<AccountDeletionPreparer> = emptySet(),
    ): TokenManager = TokenManager(
        cache = cache,
        store = store,
        remote = remote,
        cleaners = cleaners,
        preparers = preparers,
        scope = backgroundScope + UnconfinedTestDispatcher(testScheduler),
    ).apply { start() }

    @Test
    fun `refresh - 다른 호출이 이미 회전했으면 네트워크 없이 그 토큰을 쓴다`() = runTest {
        persisted.value = storedSession(accessToken = NEW_ACCESS, refreshToken = NEW_REFRESH)
        val manager = tokenManager()

        // 401을 받은 요청이 들고 있던 토큰(stale)과 현재 토큰이 다르다 = 이미 누가 회전시켰다.
        assertThat(manager.refreshBlocking(STALE_ACCESS)).isEqualTo(NEW_ACCESS)

        coVerify(exactly = 0) { remote.refresh(any()) }
    }

    @Test
    fun `refresh - 아직 아무도 회전하지 않았으면 실제로 교체한다`() = runTest {
        // 대조군: 위 단축 평가가 "항상 재사용"으로 무너지면 회전 자체가 사라진다.
        persisted.value = storedSession(accessToken = STALE_ACCESS, refreshToken = OLD_REFRESH)
        val manager = tokenManager()
        coEvery { remote.refresh(any()) } returns tokens()

        assertThat(manager.refreshBlocking(STALE_ACCESS)).isEqualTo(NEW_ACCESS)

        coVerify(exactly = 1) { remote.refresh(RefreshRequestDto(OLD_REFRESH)) }
    }

    @Test
    fun `refresh - 동시 401 두 건이 refresh를 한 번만 부른다`() = runTest {
        persisted.value = storedSession(accessToken = STALE_ACCESS, refreshToken = OLD_REFRESH)
        val manager = tokenManager()
        val firstCallEntered = CountDownLatch(1)
        val releaseNetwork = CompletableDeferred<Unit>()
        coEvery { remote.refresh(any()) } coAnswers {
            firstCallEntered.countDown()
            releaseNetwork.await()
            tokens()
        }

        // 실제 스레드로 겹친다 — 프로덕션에서도 OkHttp Authenticator 스레드가 blocking 호출한다.
        val first = async(Dispatchers.IO) { manager.refreshBlocking(STALE_ACCESS) }
        // 첫 호출이 네트워크에 들어간 뒤에야 겹친다 — 못 들어갔으면 겹침이 성립하지 않으므로
        // 무한 대기 대신 여기서 실패한다.
        val entered = withContext(Dispatchers.IO) {
            firstCallEntered.await(OVERLAP_TIMEOUT_SEC, TimeUnit.SECONDS)
        }
        assertThat(entered).isTrue()
        val second = async(Dispatchers.IO) { manager.refreshBlocking(STALE_ACCESS) }
        releaseNetwork.complete(Unit)

        assertThat(first.await()).isEqualTo(NEW_ACCESS)
        assertThat(second.await()).isEqualTo(NEW_ACCESS)
        // 두 번째가 다시 나가면 소비된 refresh 토큰 재사용 — 서버가 도난으로 보고 로그아웃시킨다.
        coVerify(exactly = 1) { remote.refresh(any()) }
    }

    @Test
    fun `refresh - 회전은 access·refresh 두 토큰을 모두 교체한다`() = runTest {
        persisted.value = storedSession(accessToken = STALE_ACCESS, refreshToken = OLD_REFRESH)
        val manager = tokenManager()
        coEvery { remote.refresh(any()) } returns tokens()

        manager.refreshBlocking(STALE_ACCESS)

        assertThat(cache.token()).isEqualTo(NEW_ACCESS)
        // refresh 토큰을 안 바꾸면 다음 401이 이미 소비된 토큰으로 나간다(rotation 서버 계약).
        assertThat(cache.refreshToken()).isEqualTo(NEW_REFRESH)
        assertThat(persistedSession().refreshToken).isEqualTo(NEW_REFRESH)
    }

    @Test
    fun `refresh - 오프라인 실패는 세션을 비우지 않는다`() = runTest {
        // 게스트에는 재로그인이 없다 — 여기서 비우면 복구가 새 계정이 되어 서버에 쌓인 대화와
        // 계측 신원이 영구히 끊긴다. 토큰은 멀쩡하고 닿지 못했을 뿐이므로 다음 401이 다시 시도한다.
        persisted.value = storedSession(accessToken = STALE_ACCESS, refreshToken = OLD_REFRESH)
        val manager = tokenManager()
        coEvery { remote.refresh(any()) } throws IOException("offline")

        assertThat(manager.refreshBlocking(STALE_ACCESS)).isNull()

        assertThat(cache.refreshToken()).isEqualTo(OLD_REFRESH)
        assertThat(cache.authState.value).isEqualTo(AuthState.Authenticated)
        coVerify(exactly = 0) { store.clear() }
    }

    @Test
    fun `refresh - 서버 5xx도 세션을 비우지 않는다`() = runTest {
        // 5xx는 토큰의 유효성에 대해 아무 말도 하지 않는다.
        persisted.value = storedSession(accessToken = STALE_ACCESS, refreshToken = OLD_REFRESH)
        val manager = tokenManager()
        coEvery { remote.refresh(any()) } throws httpError(500)

        assertThat(manager.refreshBlocking(STALE_ACCESS)).isNull()

        assertThat(cache.refreshToken()).isEqualTo(OLD_REFRESH)
        coVerify(exactly = 0) { store.clear() }
    }

    @Test
    fun `refresh - 응답에 한쪽 토큰만 오면 커밋하지 않고 강제 로그아웃`() = runTest {
        persisted.value = storedSession(accessToken = STALE_ACCESS, refreshToken = OLD_REFRESH)
        val manager = tokenManager()
        coEvery { remote.refresh(any()) } returns tokens(refresh = null)

        // persist()의 require를 여기서 앞당기지 않으면 OkHttp Authenticator 안에서 던져
        // 인증 실패가 아니라 크래시가 된다.
        assertThat(manager.refreshBlocking(STALE_ACCESS)).isNull()

        assertThat(cache.token()).isNull()
        coVerify(exactly = 1) { store.clear() }
    }

    @Test
    fun `forgetSession - 영속 사본을 먼저 비운다`() = runTest {
        persisted.value = storedSession(refreshToken = OLD_REFRESH)
        val manager = tokenManager()
        var cacheAtPersistClear: String? = null
        coEvery { store.clear() } answers {
            cacheAtPersistClear = cache.refreshToken()
            persisted.value = null
        }

        manager.forgetSession()

        assertThat(cacheAtPersistClear).isEqualTo(OLD_REFRESH)
        assertThat(cache.refreshToken()).isNull()
    }

    @Test
    fun `forgetSession - 호출 스코프가 걷혀도 로컬 clear를 끝낸다`() = runTest {
        // clear의 인증 상태 전환으로 호출자 스코프가 걷힐 수 있다 — 취소 가능한 자리면 자기가
        // 유발한 전환에 자신이 잘려 토큰만 남은 반쪽 상태가 된다.
        persisted.value = storedSession(refreshToken = OLD_REFRESH)
        val manager = tokenManager()
        val job = Job()
        var finished = false
        coEvery { store.clear() } coAnswers {
            job.cancel()
            currentCoroutineContext().ensureActive()
            persisted.value = null
            finished = true
        }

        CoroutineScope(UnconfinedTestDispatcher(testScheduler) + job)
            .launch { manager.forgetSession() }

        assertThat(finished).isTrue()
    }

    @Test
    fun `refresh - 세션이 없으면 저장소를 건드리지 않는다`() = runTest {
        val manager = tokenManager()

        assertThat(manager.refreshBlocking(STALE_ACCESS)).isNull()

        coVerify(exactly = 0) { store.clear() }
    }

    @Test
    fun `persist - 영속 사본보다 인메모리 스냅샷을 먼저 쓴다`() = runTest {
        val manager = tokenManager()
        var memoryAtPersist: String? = null
        coEvery { store.write(any(), any()) } answers {
            memoryAtPersist = cache.token()
            persisted.value = firstArg()
        }

        manager.persist(AuthTokens(NEW_ACCESS, NEW_REFRESH))

        // 순서가 뒤집히면 로그인 직후 나가는 요청이 아직 비어 있는 스냅샷을 읽는다.
        assertThat(memoryAtPersist).isEqualTo(NEW_ACCESS)
    }

    @Test
    fun `persist - access 토큰이 비면 던지고 아무것도 커밋하지 않는다`() = runTest {
        val manager = tokenManager()

        val thrown = runCatching { manager.persist(AuthTokens("   ", NEW_REFRESH)) }.exceptionOrNull()

        assertThat(thrown).isInstanceOf(IllegalArgumentException::class.java)
        assertThat(cache.token()).isNull()
        coVerify(exactly = 0) { store.write(any(), any()) }
    }

    @Test
    fun `persist - refresh 토큰이 비면 던지고 아무것도 커밋하지 않는다`() = runTest {
        val manager = tokenManager()
        // access만 있는 세션은 만료 즉시 되살릴 방법이 없다 — 저장하면 조용히 죽은 세션이 된다.
        val thrown = runCatching { manager.persist(AuthTokens(NEW_ACCESS, "")) }.exceptionOrNull()

        assertThat(thrown).isInstanceOf(IllegalArgumentException::class.java)
        assertThat(cache.token()).isNull()
        coVerify(exactly = 0) { store.write(any(), any()) }
    }

    @Test
    fun `refresh - 회전 뒤 쓰기가 실패해도 새 토큰을 돌려주고 재시도로 파일에 남긴다`() = runTest {
        persisted.value = storedSession(accessToken = STALE_ACCESS, refreshToken = OLD_REFRESH)
        val manager = tokenManager()
        coEvery { remote.refresh(any()) } returns tokens()
        diskFull = true

        // 던지면 회전된 새 토큰을 쥔 요청이 실패한다 — 서버는 옛 refresh 토큰을 이미 폐기했다.
        assertThat(manager.refreshBlocking(STALE_ACCESS)).isEqualTo(NEW_ACCESS)

        assertThat(cache.refreshToken()).isEqualTo(NEW_REFRESH)
        assertThat(persisted.value?.refreshToken).isEqualTo(OLD_REFRESH)

        diskFull = false
        advanceTimeBy(WRITE_RETRY_MS)
        runCurrent()

        assertThat(persisted.value).isEqualTo(AuthTokens(NEW_ACCESS, NEW_REFRESH))
    }

    @Test
    fun `persist - 쓰기가 실패해 재시도가 대기 중일 때 forgetSession하면 옛 세션이 되살아나지 않는다`() = runTest {
        val manager = tokenManager()
        diskFull = true
        manager.persist(AuthTokens(NEW_ACCESS, NEW_REFRESH))

        manager.forgetSession()
        diskFull = false
        advanceTimeBy(WRITE_RETRY_MS)
        runCurrent()

        // 지연 뒤의 재시도가 비워진 파일에 로그아웃한 세션을 다시 쓰면 다음 콜드스타트가 그 세션을 되살린다.
        assertThat(persisted.value).isNull()
        assertThat(cache.token()).isNull()
    }

    @Test
    fun `persist - 앞선 쓰기가 실패했어도 뒤 커밋이 성공하면 옛 재시도가 덮어쓰지 않는다`() = runTest {
        val manager = tokenManager()
        val older = AuthTokens("access-older", "refresh-older")
        val newer = AuthTokens(NEW_ACCESS, NEW_REFRESH)
        diskFull = true
        manager.persist(older)
        diskFull = false
        manager.persist(newer)

        advanceTimeBy(WRITE_RETRY_MS)
        runCurrent()

        assertThat(persisted.value).isEqualTo(newer)
        assertThat(cache.token()).isEqualTo(NEW_ACCESS)
    }

    @Test
    fun `persist - 호출 스코프가 걷혀도 실패한 쓰기를 재시도한다`() = runTest {
        // cache.set의 인증 상태 전환으로 로그인 스코프가 걷히는 상황 — 취소가 IOException catch를
        // 지나치면 재시도 없이 파일엔 옛 세션이 남는다.
        val manager = tokenManager()
        val job = Job()
        var failed = false
        coEvery { store.write(any(), any()) } coAnswers {
            if (!failed) {
                failed = true
                job.cancel()
                currentCoroutineContext().ensureActive()
                throw IOException("disk full")
            }
            if (secondArg<() -> Boolean>()()) persisted.value = firstArg()
        }

        CoroutineScope(UnconfinedTestDispatcher(testScheduler) + job)
            .launch { manager.persist(AuthTokens(NEW_ACCESS, NEW_REFRESH)) }
        advanceTimeBy(WRITE_RETRY_MS)
        runCurrent()

        assertThat(persisted.value).isEqualTo(AuthTokens(NEW_ACCESS, NEW_REFRESH))
    }

    @Test
    fun `refresh - 서버가 토큰을 거절하면 메모리와 영속 사본을 모두 비우고 null`() = runTest {
        // 대조군: 위 두 건이 "항상 유지"로 무너지면 회수된 세션이 영영 남는다.
        persisted.value = storedSession(accessToken = STALE_ACCESS, refreshToken = OLD_REFRESH)
        val manager = tokenManager()
        coEvery { remote.refresh(any()) } throws httpError(401)

        assertThat(manager.refreshBlocking(STALE_ACCESS)).isNull()

        assertThat(cache.token()).isNull()
        assertThat(cache.authState.value).isEqualTo(AuthState.Unauthenticated)
        coVerify(exactly = 1) { store.clear() }
    }

    @Test
    fun `refresh - 취소는 강제 로그아웃이 아니다`() = runTest {
        persisted.value = storedSession(accessToken = STALE_ACCESS, refreshToken = OLD_REFRESH)
        val manager = tokenManager()
        coEvery { remote.refresh(any()) } throws CancellationException("scope gone")

        val thrown = runCatching { manager.refreshBlocking(STALE_ACCESS) }.exceptionOrNull()

        // 취소를 실패로 접으면 서버가 거절한 적도 없는데 세션이 지워져 정상 사용자가 쫓겨난다.
        assertThat(thrown).isInstanceOf(CancellationException::class.java)
        assertThat(cache.refreshToken()).isEqualTo(OLD_REFRESH)
        coVerify(exactly = 0) { store.clear() }
    }

    @Test
    fun `refresh - 응답에 userId가 없으면 저장된 값을 승계한다`() = runTest {
        persisted.value = storedSession(
            accessToken = STALE_ACCESS,
            refreshToken = OLD_REFRESH,
            userId = USER_ID,
        )
        val manager = tokenManager()
        // 서버가 필드를 빠뜨린 응답 — 부재는 "모른다"이지 "없다"가 아니다.
        coEvery { remote.refresh(any()) } returns tokens()

        manager.refreshBlocking(STALE_ACCESS)

        assertThat(persistedSession().userId).isEqualTo(USER_ID)
        assertThat(cache.userId()).isEqualTo(USER_ID)
    }

    @Test
    fun `persist - 실린 userId가 계측 신원 스트림에 실린다`() = runTest {
        val manager = tokenManager()

        manager.persist(AuthTokens(NEW_ACCESS, NEW_REFRESH, userId = USER_ID))

        assertThat(persistedSession().userId).isEqualTo(USER_ID)
        // 이 모듈은 GA4·리플레이를 모른다 — 값만 노출하고 배선은 컴포지션 루트가 한다.
        assertThat(manager.userId.value).isEqualTo(USER_ID)
    }

    @Test
    fun `start 이전에는 하이드레이션이 돌지 않는다`() = runTest {
        persisted.value = storedSession(userId = USER_ID)

        // 생성자에 관찰을 걸면 "누가 이 싱글턴을 먼저 주입하느냐"에 시점이 달린다.
        val manager = TokenManager(
            cache = cache,
            store = store,
            remote = remote,
            cleaners = emptySet(),
            preparers = emptySet(),
            scope = backgroundScope + UnconfinedTestDispatcher(testScheduler),
        )

        assertThat(cache.authState.value).isEqualTo(AuthState.Loading)
        assertThat(manager.userId.value).isNull()

        manager.start()

        assertThat(cache.authState.value).isEqualTo(AuthState.Authenticated)
    }

    @Test
    fun `start는 두 번 불러도 수집을 한 번만 건다`() = runTest {
        persisted.value = storedSession(userId = USER_ID)
        val manager = tokenManager()

        manager.start()

        assertThat(manager.userId.value).isEqualTo(USER_ID)
        verify(exactly = 1) { store.session }
    }

    @Test
    fun `콜드스타트 - 첫 방출이 인메모리 스냅샷과 계측 신원을 세운다`() = runTest {
        persisted.value = storedSession(userId = USER_ID)

        val manager = tokenManager()

        assertThat(cache.token()).isEqualTo(NEW_ACCESS)
        assertThat(cache.authState.value).isEqualTo(AuthState.Authenticated)
        // 여기가 빠지면 재실행 후 모든 이벤트가 익명으로 나간다.
        assertThat(manager.userId.value).isEqualTo(USER_ID)
    }

    @Test
    fun `하이드레이션 뒤 늦은 파일 방출은 메모리 세션을 덮지 않는다`() = runTest {
        persisted.value = storedSession(userId = USER_ID)
        val manager = tokenManager()
        diskFull = true
        manager.persist(AuthTokens("new-access", "new-refresh", USER_ID))

        persisted.value = null
        persisted.value = storedSession()

        assertThat(cache.token()).isEqualTo("new-access")
        assertThat(manager.userId.value).isEqualTo(USER_ID)
    }

    @Test
    fun `refresh - 응답에 userId가 실려 있어도 저장된 값을 바꾸지 않는다`() = runTest {
        // 계측 신원의 출처는 발급 응답 하나다. 회전은 같은 사용자의 토큰을 바꿀 뿐이므로 갱신 응답이
        // 무엇을 싣든 저장된 정본이 기준이고, 서버가 다른 값을 보내도 그것을 따라가지 않는다.
        persisted.value = storedSession(accessToken = STALE_ACCESS, refreshToken = OLD_REFRESH, userId = USER_ID)
        val manager = tokenManager()
        coEvery { remote.refresh(any()) } returns tokens(userId = "other-user-id")

        manager.refreshBlocking(STALE_ACCESS)

        assertThat(persistedSession().userId).isEqualTo(USER_ID)
        assertThat(cache.userId()).isEqualTo(USER_ID)
    }

    @Test
    fun `guest - 저장된 세션이 있으면 발급하지 않는다`() = runTest {
        // 서버 발급은 멱등하지 않다 — 부르는 순간 그 사용자는 조용히 새 계정이 되고 서버에 남은
        // 이전 대화에 닿지 못한다. 콜드스타트마다 계정이 하나씩 늘어난다.
        persisted.value = storedSession(userId = USER_ID)
        val manager = tokenManager()

        val beforeCommit: suspend () -> Unit = mockk(relaxed = true)

        assertThat(manager.ensureGuestSession(beforeCommit).getOrNull()).isFalse()

        coVerify(exactly = 0) { remote.guest(any()) }
        coVerify(exactly = 0) { beforeCommit() }
        assertThat(cache.userId()).isEqualTo(USER_ID)
    }

    @Test
    fun `guest - 하이드레이션 전이라 캐시가 비어도 저장된 세션이 있으면 발급하지 않는다`() = runTest {
        // 이미 로그인한 사용자가 앱을 업데이트하고 연 순간이다: 저장 사본엔 세션이 있지만 start()의
        // 첫 방출이 아직 캐시에 닿지 않았다. 캐시만 보면 "세션 없음"으로 읽혀 그 사용자가 조용히
        // 새 계정이 되고 서버에 쌓인 이전 대화에 닿지 못한다.
        persisted.value = storedSession(userId = USER_ID)
        val manager = TokenManager(
            cache = cache,
            store = store,
            remote = remote,
            cleaners = emptySet(),
            preparers = emptySet(),
            scope = backgroundScope + UnconfinedTestDispatcher(testScheduler),
        )
        // start()를 부르지 않아 하이드레이션이 걸리지 않은 상태 — 캐시는 비어 있다.
        assertThat(cache.refreshToken()).isNull()

        assertThat(manager.ensureGuestSession().getOrNull()).isFalse()

        coVerify(exactly = 0) { remote.guest(any()) }
    }

    @Test
    fun `guest - 저장 사본을 읽지 못하면 발급하지 않고 실패한다`() = runTest {
        // 세션 유무를 모르는 채 발급하면 기존 사용자를 새 계정으로 덮을 수 있다 — 닫히는 쪽으로 실패한다.
        every { store.session } returns flow { throw IOException("store unreadable") }
        val manager = TokenManager(
            cache = cache,
            store = store,
            remote = remote,
            cleaners = emptySet(),
            preparers = emptySet(),
            scope = backgroundScope + UnconfinedTestDispatcher(testScheduler),
        )

        assertThat(manager.ensureGuestSession().isFailure).isTrue()

        coVerify(exactly = 0) { remote.guest(any()) }
    }

    @Test
    fun `읽기 에러가 이어지는 동안 Loading에 머물고 Unauthenticated가 나오지 않는다`() = runTest {
        var attempts = 0
        every { store.session } returns flow { attempts++; throw IOException("store unreadable") }
        val states = mutableListOf<AuthState>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            cache.authState.collect { states += it }
        }

        tokenManager()
        advanceTimeBy(READ_RETRY_MS)
        runCurrent()
        advanceTimeBy(READ_RETRY_MS)
        runCurrent()

        assertThat(attempts).isAtLeast(3)
        assertThat(states).containsExactly(AuthState.Loading)
    }

    @Test
    fun `읽기 에러 동안 게스트 발급은 실패하고 발급을 부르지 않는다`() = runTest {
        every { store.session } returns flow { throw IOException("store unreadable") }
        val manager = tokenManager()

        val result = manager.ensureGuestSession()

        assertThat(result.exceptionOrNull()).isInstanceOf(IOException::class.java)
        coVerify(exactly = 0) { remote.guest(any()) }
        assertThat(manager.authState.value).isEqualTo(AuthState.Loading)
    }

    @Test
    fun `읽기가 몇 번 실패한 뒤 성공하면 저장된 세션으로 Authenticated가 된다`() = runTest {
        var attempts = 0
        every { store.session } returns flow {
            if (attempts++ < 2) throw IOException("store unreadable")
            emitAll(persisted)
        }
        persisted.value = storedSession(userId = USER_ID)

        val manager = tokenManager()
        assertThat(manager.authState.value).isEqualTo(AuthState.Loading)
        advanceTimeBy(READ_RETRY_MS)
        runCurrent()
        assertThat(manager.authState.value).isEqualTo(AuthState.Loading)
        advanceTimeBy(READ_RETRY_MS)
        runCurrent()

        assertThat(manager.authState.value).isEqualTo(AuthState.Authenticated)
        assertThat(cache.token()).isEqualTo(NEW_ACCESS)
        assertThat(manager.userId.value).isEqualTo(USER_ID)
    }

    @Test
    fun `읽기 에러 동안 refresh는 세션을 비우지 않는다`() = runTest {
        every { store.session } returns flow { throw IOException("store unreadable") }
        val manager = tokenManager()

        assertThat(manager.refreshBlocking(STALE_ACCESS)).isNull()

        coVerify(exactly = 0) { store.clear() }
        coVerify(exactly = 0) { remote.refresh(any()) }
        assertThat(manager.authState.value).isEqualTo(AuthState.Loading)
    }

    @Test
    fun `guest - 동시 호출 두 건이 발급을 한 번만 부른다`() = runTest {
        val manager = tokenManager()
        val firstCallEntered = CompletableDeferred<Unit>()
        val releaseNetwork = CompletableDeferred<Unit>()
        coEvery { remote.guest(any()) } coAnswers {
            firstCallEntered.complete(Unit)
            releaseNetwork.await()
            tokens()
        }

        val first = async { manager.ensureGuestSession() }
        firstCallEntered.await()
        val second = async { manager.ensureGuestSession() }
        // 두 번째가 갱신과 공유하는 mutex에서 실제로 막히는 지점까지 진행시킨다.
        runCurrent()
        releaseNetwork.complete(Unit)

        assertThat(first.await().getOrNull()).isTrue()
        // 락을 넘겨받은 뒤 검사가 다시 돌아 이미 커밋된 세션을 본다 — 검사가 락 밖이면 둘 다 발급한다.
        assertThat(second.await().getOrNull()).isFalse()
        coVerify(exactly = 1) { remote.guest(any()) }
    }

    @Test
    fun `guest - 발급이 실패하면 커밋 없이 실패를 싣고 다음 호출이 재시도한다`() = runTest {
        val manager = tokenManager()
        coEvery { remote.guest(any()) } throws IOException("offline")

        val failed = manager.ensureGuestSession()

        // 실패 분류와 사용자 문구는 feature:login이 맡는다 — 여기선 그대로 싣는다.
        assertThat(failed.exceptionOrNull()).isInstanceOf(IOException::class.java)
        assertThat(cache.refreshToken()).isNull()
        assertThat(cache.authState.value).isEqualTo(AuthState.Unauthenticated)
        coVerify(exactly = 0) { store.write(any(), any()) }

        coEvery { remote.guest(any()) } returns tokens()
        assertThat(manager.ensureGuestSession().getOrNull()).isTrue()
        coVerify(exactly = 2) { remote.guest(any()) }
    }

    @Test
    fun `guest - 응답에 한쪽 토큰만 오면 커밋하지 않고 실패한다`() = runTest {
        val manager = tokenManager()
        coEvery { remote.guest(any()) } returns tokens(refresh = null)

        val beforeCommit: suspend () -> Unit = mockk(relaxed = true)
        // access만 있는 세션은 만료 즉시 되살릴 방법이 없다 — 저장하면 조용히 죽은 세션이 된다.
        assertThat(manager.ensureGuestSession(beforeCommit).isFailure).isTrue()

        coVerify(exactly = 0) { beforeCommit() }
        assertThat(cache.token()).isNull()
        coVerify(exactly = 0) { store.write(any(), any()) }
    }

    @Test
    fun `guest - 정리와 발급 뒤 훅이 끝나기 전에는 세션을 공개하거나 저장하지 않는다`() = runTest {
        val steps = mutableListOf<String>()
        val cleaner = mockk<CacheCleaner>()
        coEvery { cleaner.clear() } answers { steps += "cleanup" }
        coEvery { remote.guest(any()) } answers {
            steps += "guest"
            tokens(userId = USER_ID)
        }
        val manager = tokenManager(setOf(cleaner))
        val entered = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val first = async {
            manager.ensureGuestSession {
                steps += "beforeCommit"
                entered.complete(Unit)
                release.await()
            }
        }
        entered.await()
        val secondHook: suspend () -> Unit = mockk(relaxed = true)
        val second = async { manager.ensureGuestSession(secondHook) }
        runCurrent()

        assertThat(steps).containsExactly("cleanup", "guest", "beforeCommit").inOrder()
        assertThat(second.isCompleted).isFalse()
        assertThat(cache.token()).isNull()
        assertThat(manager.authState.value).isEqualTo(AuthState.Unauthenticated)
        assertThat(manager.userId.value).isNull()
        assertThat(persisted.value).isNull()
        coVerify(exactly = 0) { store.write(any(), any()) }

        release.complete(Unit)
        assertThat(first.await().getOrThrow()).isTrue()
        assertThat(second.await().getOrThrow()).isFalse()
        coVerify(exactly = 1) { remote.guest(any()) }
        coVerify(exactly = 0) { secondHook() }
        assertThat(manager.authState.value).isEqualTo(AuthState.Authenticated)
        assertThat(persistedSession().userId).isEqualTo(USER_ID)
    }

    @Test
    fun `guest - 훅 실패는 세션을 커밋하지 않고 다음 시작에서 다시 실행한다`() = runTest {
        val manager = tokenManager()
        coEvery { remote.guest(any()) } returns tokens()
        val error = IOException("before commit failed")

        assertThat(manager.ensureGuestSession { throw error }.exceptionOrNull()).isSameInstanceAs(error)

        assertThat(cache.token()).isNull()
        assertThat(persisted.value).isNull()
        coVerify(exactly = 0) { store.write(any(), any()) }
        val beforeCommit: suspend () -> Unit = mockk(relaxed = true)
        assertThat(manager.ensureGuestSession(beforeCommit).getOrThrow()).isTrue()
        coVerify(exactly = 1) { beforeCommit() }
    }

    @Test
    fun `guest - 훅 도중 취소되면 토큰 없이 남은 샘플을 다음 콜드 시작에서 정리한다`() = runTest {
        val samples = mutableListOf<String>()
        val cleaner = mockk<CacheCleaner>()
        coEvery { cleaner.clear() } answers { samples.clear() }
        coEvery { remote.guest(any()) } returns tokens()
        val manager = tokenManager(setOf(cleaner))
        val entered = CompletableDeferred<Unit>()
        val guest = async {
            manager.ensureGuestSession {
                samples += "partial"
                entered.complete(Unit)
                awaitCancellation()
            }
        }
        entered.await()
        guest.cancel()
        guest.join()

        assertThat(runCatching { guest.await() }.exceptionOrNull()).isInstanceOf(CancellationException::class.java)
        assertThat(cache.token()).isNull()
        assertThat(persisted.value).isNull()
        assertThat(samples).containsExactly("partial")
        coVerify(exactly = 0) { store.write(any(), any()) }

        val restarted = TokenManager(
            cache = TokenMemoryCache(),
            store = store,
            remote = remote,
            cleaners = setOf(cleaner),
            preparers = emptySet(),
            scope = backgroundScope + UnconfinedTestDispatcher(testScheduler),
        )
        restarted.start()

        assertThat(restarted.authState.value).isEqualTo(AuthState.Unauthenticated)
        assertThat(samples).isEmpty()
        coVerify(exactly = 2) { cleaner.clear() }
        assertThat(restarted.ensureGuestSession { samples += "complete" }.getOrThrow()).isTrue()
        assertThat(samples).containsExactly("complete")
        assertThat(restarted.authState.value).isEqualTo(AuthState.Authenticated)
    }

    @Test
    fun `guest - 훅이 취소된 채 정상 반환해도 토큰을 커밋하지 않는다`() = runTest {
        val manager = tokenManager()
        coEvery { remote.guest(any()) } returns tokens()
        val guest = async {
            manager.ensureGuestSession {
                checkNotNull(currentCoroutineContext()[Job]).cancel()
            }
        }

        assertThat(runCatching { guest.await() }.exceptionOrNull()).isInstanceOf(CancellationException::class.java)
        assertThat(cache.token()).isNull()
        assertThat(cache.authState.value).isEqualTo(AuthState.Unauthenticated)
        assertThat(persisted.value).isNull()
        coVerify(exactly = 0) { store.write(any(), any()) }
    }

    @Test
    fun `guest - 발급 성공은 두 사본과 계측 신원을 함께 세운다`() = runTest {
        val manager = tokenManager()
        val body = slot<GuestRequestDto>()
        coEvery { remote.guest(capture(body)) } returns tokens(userId = USER_ID)

        assertThat(manager.ensureGuestSession().getOrNull()).isTrue()

        assertThat(body.captured.deviceInfo).isNotEmpty()
        assertThat(cache.token()).isEqualTo(NEW_ACCESS)
        assertThat(cache.refreshToken()).isEqualTo(NEW_REFRESH)
        assertThat(cache.userId()).isEqualTo(USER_ID)
        assertThat(cache.authState.value).isEqualTo(AuthState.Authenticated)
        val stored = persistedSession()
        assertThat(stored.accessToken).isEqualTo(NEW_ACCESS)
        assertThat(stored.refreshToken).isEqualTo(NEW_REFRESH)
        // 식별자는 서버가 만든다 — 클라이언트가 난수를 만들면 재설치마다 다른 사람이 된다.
        assertThat(stored.userId).isEqualTo(USER_ID)
    }

    private fun persistedSession(): AuthTokens {
        val written = slot<AuthTokens>()
        coVerify { store.write(capture(written), any()) }
        return written.captured
    }

    @Test
    fun `forgetSession - 인증 상태를 바꾼 뒤 등록된 삭제를 돌리고 다 끝나야 돌아온다`() = runTest {
        persisted.value = storedSession(refreshToken = OLD_REFRESH)
        val gate = CompletableDeferred<Unit>()
        var stateAtClear: AuthState? = null
        val cleaner = RecordingCleaner {
            stateAtClear = cache.authState.value
            gate.await()
        }
        val manager = tokenManager(setOf(cleaner))

        val forget = launch(UnconfinedTestDispatcher(testScheduler)) { manager.forgetSession() }

        assertThat(stateAtClear).isEqualTo(AuthState.Unauthenticated)
        assertThat(forget.isCompleted).isFalse()
        gate.complete(Unit)
        runCurrent()
        assertThat(forget.isCompleted).isTrue()
        assertThat(cleaner.calls.get()).isEqualTo(1)
    }

    @Test
    fun `forgetSession - 등록된 삭제를 동시에 시작한다`() = runTest {
        persisted.value = storedSession(refreshToken = OLD_REFRESH)
        val gate = CompletableDeferred<Unit>()
        val first = RecordingCleaner { gate.await() }
        val second = RecordingCleaner { gate.await() }
        val manager = tokenManager(setOf(first, second))

        launch(UnconfinedTestDispatcher(testScheduler)) { manager.forgetSession() }

        // 앞의 삭제가 끝나기 전에 뒤의 삭제가 시작됐다 = 순서 없이 병렬로 돈다.
        assertThat(first.calls.get()).isEqualTo(1)
        assertThat(second.calls.get()).isEqualTo(1)
        gate.complete(Unit)
    }

    @Test
    fun `forgetSession - 토큰 파일 비우기가 실패하면 삭제를 돌리지 않고 Authenticated로 남는다`() = runTest {
        persisted.value = storedSession(refreshToken = OLD_REFRESH)
        val cleaner = RecordingCleaner()
        val manager = tokenManager(setOf(cleaner))
        coEvery { store.clear() } throws IOException("disk error")

        val result = runCatching { manager.forgetSession() }

        assertThat(generateSequence(result.exceptionOrNull()) { it.cause }.any { it is IOException }).isTrue()
        assertThat(cleaner.calls.get()).isEqualTo(0)
        assertThat(cache.authState.value).isEqualTo(AuthState.Authenticated)
    }

    @Test
    fun `forgetSession - 호출 스코프가 걷혀도 등록된 삭제를 끝까지 돌린다`() = runTest {
        // 앱 초기화는 화면을 떠나면서 호출한 쪽의 작업이 취소된다.
        persisted.value = storedSession(refreshToken = OLD_REFRESH)
        val job = Job()
        var finished = false
        val cleaner = RecordingCleaner {
            job.cancel()
            currentCoroutineContext().ensureActive()
            finished = true
        }
        val manager = tokenManager(setOf(cleaner))

        CoroutineScope(UnconfinedTestDispatcher(testScheduler) + job)
            .launch { manager.forgetSession() }

        assertThat(finished).isTrue()
    }

    @Test
    fun `refresh - 동시 401 두 건이 거절돼도 등록된 삭제는 한 번만 돈다`() = runTest {
        persisted.value = storedSession(accessToken = STALE_ACCESS, refreshToken = OLD_REFRESH)
        val cleaner = RecordingCleaner()
        val manager = tokenManager(setOf(cleaner))
        val firstCallEntered = CountDownLatch(1)
        val releaseNetwork = CompletableDeferred<Unit>()
        coEvery { remote.refresh(any()) } coAnswers {
            firstCallEntered.countDown()
            releaseNetwork.await()
            throw httpError(401)
        }

        val first = async(Dispatchers.IO) { manager.refreshBlocking(STALE_ACCESS) }
        val entered = withContext(Dispatchers.IO) {
            firstCallEntered.await(OVERLAP_TIMEOUT_SEC, TimeUnit.SECONDS)
        }
        assertThat(entered).isTrue()
        val second = async(Dispatchers.IO) { manager.refreshBlocking(STALE_ACCESS) }
        // 두 번째가 mutex 앞에 설 시간 — mutex가 없으면 이 사이 두 번째도 refresh로 들어간다.
        withContext(Dispatchers.IO) { Thread.sleep(OVERLAP_SETTLE_MS) }
        releaseNetwork.complete(Unit)

        assertThat(first.await()).isNull()
        assertThat(second.await()).isNull()
        coVerify(exactly = 1) { remote.refresh(any()) }
        assertThat(cleaner.calls.get()).isEqualTo(1)
    }

    @Test
    fun `refresh - 강제 로그아웃이 지우는 동안 요청한 게스트 발급은 다 지운 뒤에 나간다`() = runTest {
        persisted.value = storedSession(accessToken = STALE_ACCESS, refreshToken = OLD_REFRESH)
        val clearEntered = CountDownLatch(1)
        val releaseClear = CompletableDeferred<Unit>()
        val cleaner = RecordingCleaner {
            clearEntered.countDown()
            releaseClear.await()
        }
        val manager = tokenManager(setOf(cleaner))
        coEvery { remote.refresh(any()) } throws httpError(401)
        val guestCalled = CountDownLatch(1)
        coEvery { remote.guest(any()) } answers {
            guestCalled.countDown()
            tokens()
        }

        // 실제 스레드 — 프로덕션에서도 OkHttp Authenticator 스레드가 mutex를 쥔 채 지운다.
        val refresh = async(Dispatchers.IO) { manager.refreshBlocking(STALE_ACCESS) }
        val entered = withContext(Dispatchers.IO) {
            clearEntered.await(OVERLAP_TIMEOUT_SEC, TimeUnit.SECONDS)
        }
        assertThat(entered).isTrue()
        val guest = async(Dispatchers.IO) { manager.ensureGuestSession() }
        // 발급이 지우기 전에 나가면 새 세션이 이전 계정의 데이터를 본다.
        val issuedWhileClearing = withContext(Dispatchers.IO) {
            guestCalled.await(OVERLAP_SETTLE_MS, TimeUnit.MILLISECONDS)
        }
        assertThat(issuedWhileClearing).isFalse()
        releaseClear.complete(Unit)

        assertThat(refresh.await()).isNull()
        assertThat(guest.await().getOrNull()).isTrue()
    }

    @Test
    fun `start - 첫 하이드레이션이 세션 없음이면 다 지운 뒤에 Unauthenticated가 된다`() = runTest {
        val gate = CompletableDeferred<Unit>()
        val cleaner = RecordingCleaner { gate.await() }

        val manager = tokenManager(setOf(cleaner))

        assertThat(cleaner.calls.get()).isEqualTo(1)
        assertThat(manager.authState.value).isEqualTo(AuthState.Loading)
        gate.complete(Unit)
        runCurrent()
        assertThat(manager.authState.value).isEqualTo(AuthState.Unauthenticated)

        // 이후 방출(로그인 커밋)은 하이드레이션이 아니라 다시 지우지 않는다.
        manager.persist(storedSession())
        assertThat(cleaner.calls.get()).isEqualTo(1)
    }

    @Test
    fun `start - 첫 하이드레이션 삭제 중 들어온 커밋은 재시도해야 한다`() = runTest {
        val gate = CompletableDeferred<Unit>()
        val cleaner = RecordingCleaner { gate.await() }
        val manager = tokenManager(setOf(cleaner))

        val save = async { runCatching { manager.persist(storedSession()) } }
        runCurrent()
        val committedEarly = cache.authState.value == AuthState.Authenticated
        gate.complete(Unit)

        assertThat(save.await().isFailure).isTrue()
        assertThat(committedEarly).isFalse()
        manager.persist(storedSession())
        assertThat(manager.authState.value).isEqualTo(AuthState.Authenticated)
    }

    @Test
    fun `start - 저장된 세션으로 시작하면 지우지 않는다`() = runTest {
        persisted.value = storedSession()
        val cleaner = RecordingCleaner()

        val manager = tokenManager(setOf(cleaner))

        assertThat(manager.authState.value).isEqualTo(AuthState.Authenticated)
        assertThat(cleaner.calls.get()).isEqualTo(0)
    }

    @Test
    fun `start - 읽기 에러로 Loading에 머무는 동안에는 지우지 않는다`() = runTest {
        // 읽기 실패는 세션 없음이 아니다 — 지우면 남아 있는 세션의 데이터가 사라진다.
        every { store.session } returns flow { throw IOException("store unreadable") }
        val cleaner = RecordingCleaner()

        tokenManager(setOf(cleaner))
        advanceTimeBy(READ_RETRY_MS)
        runCurrent()

        assertThat(cleaner.calls.get()).isEqualTo(0)
        assertThat(cache.authState.value).isEqualTo(AuthState.Loading)
    }

    @Test
    fun `cleanup failure blocks guest and persist until a successful retry`() = runTest {
        persisted.value = storedSession()
        var fail = true
        val cleaner = RecordingCleaner { if (fail) throw IOException("wipe") }
        val manager = tokenManager(setOf(cleaner))
        coEvery { remote.guest(any()) } returns tokens()

        val beforeCommit: suspend () -> Unit = mockk(relaxed = true)
        assertThat(runCatching { manager.forgetSession() }.isFailure).isTrue()
        assertThat(manager.ensureGuestSession(beforeCommit).isFailure).isTrue()
        assertThat(runCatching { manager.persist(storedSession()) }.isFailure).isTrue()
        assertThat(cache.authState.value).isEqualTo(AuthState.Unauthenticated)
        coVerify(exactly = 0) { remote.guest(any()) }
        coVerify(exactly = 0) { beforeCommit() }
        coVerify(exactly = 0) { store.write(any(), any()) }

        fail = false
        assertThat(manager.ensureGuestSession(beforeCommit).getOrThrow()).isTrue()
        coVerify(exactly = 1) { beforeCommit() }
        coVerify(exactly = 1) { remote.guest(any()) }
        assertThat(cache.authState.value).isEqualTo(AuthState.Authenticated)
    }

    @Test
    fun `forget waits for every cleaner even when another fails`() = runTest {
        persisted.value = storedSession()
        val release = CompletableDeferred<Unit>()
        var finished = false
        val failing = RecordingCleaner { throw IOException("wipe") }
        val slow = RecordingCleaner { release.await(); finished = true }
        val manager = tokenManager(setOf(failing, slow))

        val result = async { runCatching { manager.forgetSession() } }
        runCurrent()
        val completedEarly = result.isCompleted
        release.complete(Unit)
        val failure = result.await()

        assertThat(completedEarly).isFalse()
        assertThat(finished).isTrue()
        assertThat(failure.isFailure).isTrue()
    }

    @Test
    fun `direct forget serializes guest issuance with cleanup`() = runTest {
        persisted.value = storedSession()
        val release = CompletableDeferred<Unit>()
        val manager = tokenManager(setOf(RecordingCleaner { release.await() }))
        coEvery { remote.guest(any()) } returns tokens()
        val forget = async { manager.forgetSession() }
        runCurrent()
        val beforeCommit: suspend () -> Unit = mockk(relaxed = true)
        val guest = async { manager.ensureGuestSession(beforeCommit) }
        runCurrent()
        val issuedEarly = guest.isCompleted
        coVerify(exactly = 0) { beforeCommit() }
        coVerify(exactly = 0) { remote.guest(any()) }
        release.complete(Unit)
        forget.await()

        assertThat(issuedEarly).isFalse()
        assertThat(guest.await().getOrThrow()).isTrue()
        coVerify(exactly = 1) { beforeCommit() }
    }

    @Test
    fun `forget invalidates an already admitted delayed token write`() = runTest {
        val manager = tokenManager()
        val release = CompletableDeferred<Unit>()
        coEvery { store.write(any(), any()) } coAnswers {
            release.await()
            if (secondArg<() -> Boolean>()()) persisted.value = firstArg()
        }
        val save = async { manager.persist(storedSession()) }
        runCurrent()
        manager.forgetSession()
        release.complete(Unit)
        save.await()

        assertThat(persisted.value).isNull()
        assertThat(cache.token()).isNull()
    }

    @Test
    fun `cold cleanup failure leaves loading and retries before issuing`() = runTest {
        var fail = true
        val cleaner = RecordingCleaner { if (fail) throw IOException("wipe") }
        val manager = tokenManager(setOf(cleaner))
        assertThat(manager.authState.value).isEqualTo(AuthState.Unauthenticated)
        assertThat(manager.ensureGuestSession().isFailure).isTrue()
        coVerify(exactly = 0) { remote.guest(any()) }

        fail = false
        coEvery { remote.guest(any()) } returns tokens()
        assertThat(manager.ensureGuestSession().getOrThrow()).isTrue()
        assertThat(cleaner.calls.get()).isEqualTo(3)
    }

    @Test
    fun `fresh persist recovers cleanup failure but queued persist is rejected`() = runTest {
        persisted.value = storedSession()
        val gate = CompletableDeferred<Unit>()
        var fail = true
        val manager = tokenManager(setOf(RecordingCleaner {
            gate.await()
            if (fail) throw IOException("wipe")
        }))
        val forget = async { runCatching { manager.forgetSession() } }
        runCurrent()
        val queued = async { runCatching { manager.persist(storedSession()) } }
        runCurrent()
        gate.complete(Unit)
        assertThat(forget.await().isFailure).isTrue()
        assertThat(queued.await().isFailure).isTrue()
        coVerify(exactly = 0) { store.write(any(), any()) }

        fail = false
        manager.persist(storedSession())
        assertThat(manager.authState.value).isEqualTo(AuthState.Authenticated)
    }

    @Test
    fun `refresh rejection with cleanup failure returns null and blocks new issuance`() = runTest {
        persisted.value = storedSession(accessToken = STALE_ACCESS)
        val manager = tokenManager(setOf(RecordingCleaner { throw IOException("wipe") }))
        coEvery { remote.refresh(any()) } throws httpError(401)

        assertThat(manager.refreshBlocking(STALE_ACCESS)).isNull()
        assertThat(manager.ensureGuestSession().isFailure).isTrue()
        coVerify(exactly = 0) { remote.guest(any()) }
    }

    @Test
    fun `local cleanup retry does not erase a later successful session`() = runTest {
        persisted.value = storedSession()
        var fail = true
        val cleaner = RecordingCleaner { if (fail) throw IOException("wipe") }
        val manager = tokenManager(setOf(cleaner))
        assertThat(runCatching { manager.forgetSession(accountDeleted = true) }.isFailure).isTrue()
        fail = false
        assertThat(manager.retryDeletedAccountCleanup()).isTrue()
        manager.persist(storedSession())

        assertThat(manager.retryDeletedAccountCleanup()).isFalse()
        assertThat(manager.authState.value).isEqualTo(AuthState.Authenticated)
        assertThat(cleaner.calls.get()).isEqualTo(2)
    }

    @Test
    fun `persist queued during cleanup retry cannot commit the superseded session`() = runTest {
        persisted.value = storedSession()
        var fail = true
        val gate = CompletableDeferred<Unit>()
        val cleaner = RecordingCleaner {
            if (fail) throw IOException("wipe")
            gate.await()
        }
        val manager = tokenManager(setOf(cleaner))
        assertThat(runCatching { manager.forgetSession(accountDeleted = true) }.isFailure).isTrue()
        fail = false
        val retry = async { manager.retryDeletedAccountCleanup() }
        runCurrent()
        val queued = async { runCatching { manager.persist(storedSession()) } }
        runCurrent()
        gate.complete(Unit)
        assertThat(retry.await()).isTrue()

        assertThat(queued.await().isFailure).isTrue()
        assertThat(cache.token()).isNull()
    }

    @Test
    fun `refresh rejection cleanup is not proof of server account deletion`() = runTest {
        persisted.value = storedSession(accessToken = STALE_ACCESS)
        val cleaner = RecordingCleaner()
        val manager = tokenManager(setOf(cleaner))
        coEvery { remote.refresh(any()) } throws httpError(401)
        coEvery { store.clear() } throws IOException("disk full")

        assertThat(manager.refreshBlocking(STALE_ACCESS)).isNull()
        assertThat(manager.authState.value).isEqualTo(AuthState.Authenticated)
        coEvery { store.clear() } answers { persisted.value = null }

        assertThat(manager.retryDeletedAccountCleanup()).isFalse()
        coVerify(exactly = 1) { store.clear() }
        assertThat(cleaner.calls.get()).isEqualTo(0)
        assertThat(cache.token()).isEqualTo(STALE_ACCESS)
    }

    @Test
    fun `generic session cleanup is not proof of server account deletion`() = runTest {
        persisted.value = storedSession()
        val manager = tokenManager()
        coEvery { store.clear() } throws IOException("disk full")
        assertThat(runCatching { manager.forgetSession() }.isFailure).isTrue()
        coEvery { store.clear() } answers { persisted.value = null }

        assertThat(manager.retryDeletedAccountCleanup()).isFalse()
        coVerify(exactly = 1) { store.clear() }
    }

    @Test
    fun `pending refresh cleanup recovers after disk repair without issuing tokens`() = runTest {
        persisted.value = storedSession(accessToken = STALE_ACCESS)
        val cleaner = RecordingCleaner()
        val manager = tokenManager(setOf(cleaner))
        coEvery { remote.refresh(any()) } throws httpError(401)
        coEvery { store.clear() } throws IOException("disk full")
        assertThat(manager.refreshBlocking(STALE_ACCESS)).isNull()
        assertThat(manager.refreshBlocking(STALE_ACCESS)).isNull()
        assertThat(manager.authState.value).isEqualTo(AuthState.Authenticated)
        coVerify(exactly = 1) { remote.refresh(any()) }

        coEvery { store.clear() } answers { persisted.value = null }
        assertThat(manager.refreshBlocking(STALE_ACCESS)).isNull()

        assertThat(manager.authState.value).isEqualTo(AuthState.Unauthenticated)
        assertThat(persisted.value).isNull()
        assertThat(cleaner.calls.get()).isEqualTo(1)
        coVerify(exactly = 1) { remote.refresh(any()) }
        coVerify(exactly = 0) { remote.guest(any()) }
    }

    @Test
    fun `confirmed account deletion survives failed local retries until success`() = runTest {
        persisted.value = storedSession()
        val manager = tokenManager()
        coEvery { store.clear() } throws IOException("disk full")
        assertThat(runCatching { manager.forgetSession(accountDeleted = true) }.isFailure).isTrue()
        assertThat(runCatching { manager.retryDeletedAccountCleanup() }.isFailure).isTrue()

        coEvery { store.clear() } answers { persisted.value = null }
        assertThat(manager.retryDeletedAccountCleanup()).isTrue()
        assertThat(manager.authState.value).isEqualTo(AuthState.Unauthenticated)
        manager.persist(storedSession())
        coEvery { store.clear() } throws IOException("disk full again")
        assertThat(runCatching { manager.forgetSession() }.isFailure).isTrue()
        assertThat(manager.retryDeletedAccountCleanup()).isFalse()
    }

    @Test
    fun `prepareAccountDeletion - 구현의 실패는 호출자에게 전파되지 않고 나머지 구현은 그대로 돈다`() = runTest {
        persisted.value = storedSession(userId = USER_ID)
        val seen = mutableListOf<String>()
        val failing = AccountDeletionPreparer { throw IOException("offline") }
        val recording = AccountDeletionPreparer { seen += it }
        val manager = tokenManager(preparers = setOf(failing, recording))

        manager.prepareAccountDeletion()

        assertThat(seen).containsExactly(USER_ID)
        assertThat(manager.authState.value).isEqualTo(AuthState.Authenticated)
    }

    @Test
    fun `prepareAccountDeletion - 세션이 없으면 아무 구현도 부르지 않는다`() = runTest {
        val calls = AtomicInteger(0)
        val manager = tokenManager(preparers = setOf(AccountDeletionPreparer { calls.incrementAndGet() }))

        manager.prepareAccountDeletion()

        assertThat(calls.get()).isEqualTo(0)
    }

    /** 실 스레드 테스트에서도 셀 수 있게 원자 카운터를 쓴다. */
    private class RecordingCleaner(
        private val onClear: suspend () -> Unit = {},
    ) : CacheCleaner {
        val calls = AtomicInteger(0)

        override suspend fun clear() {
            calls.incrementAndGet()
            onClear()
        }
    }

    private fun httpError(code: Int) = HttpResponseException(
        status = HttpResponseStatus.create(code),
        rawCode = code,
        errorRequestUrl = "https://example.test/auth/refresh",
    )

    private fun storedSession(
        accessToken: String = NEW_ACCESS,
        refreshToken: String = NEW_REFRESH,
        userId: String? = null,
    ): AuthTokens = AuthTokens(
        accessToken = accessToken,
        refreshToken = refreshToken,
        userId = userId,
    )

    private fun tokens(
        access: String? = NEW_ACCESS,
        refresh: String? = NEW_REFRESH,
        userId: String? = null,
    ): TokenResponseDto = TokenResponseDto(
        accessToken = access,
        refreshToken = refresh,
        userId = userId,
    )

    private companion object {
        const val OVERLAP_TIMEOUT_SEC = 5L
        const val OVERLAP_SETTLE_MS = 200L
        const val READ_RETRY_MS = 500L
        const val WRITE_RETRY_MS = 5_000L

        const val STALE_ACCESS = "access-stale"
        const val NEW_ACCESS = "access-new"
        const val OLD_REFRESH = "refresh-old"
        const val NEW_REFRESH = "refresh-new"

        const val USER_ID = "9b1deb4d-3b7d-4bad-9bdd-2b0d7b3dcb6d"
    }
}
