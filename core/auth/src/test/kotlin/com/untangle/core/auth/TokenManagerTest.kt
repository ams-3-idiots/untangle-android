package com.untangle.core.auth

import android.util.Log
import com.google.common.truth.Truth.assertThat
import com.untangle.core.auth.remote.AuthRemoteDataSource
import com.untangle.core.auth.remote.GuestRequestDto
import com.untangle.core.auth.remote.RefreshRequestDto
import com.untangle.core.auth.remote.TokenResponseDto
import com.untangle.core.datastore.user.StoredSession
import com.untangle.core.datastore.user.UserPreferencesDataSource
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.coVerifyOrder
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.slot
import io.mockk.verify
import io.mockk.unmockkStatic
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.plus
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.After
import org.junit.Before
import org.junit.Test
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.coroutines.cancellation.CancellationException

/**
 * 두 사본(인메모리 스냅샷 + 영속 prefs)이 함께 움직이므로 [cache]는 실체를 쓰고 prefs는 [persisted]
 * StateFlow를 감싼 mock으로 둔다 — `updateSession`/`clear`가 그 흐름에 되먹임되어 프로덕션의
 * DataStore 왕복(쓰면 collect로 되돌아옴)이 그대로 재현된다.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class TokenManagerTest {

    private val cache = TokenMemoryCache()
    private val prefs: UserPreferencesDataSource = mockk(relaxed = true)
    private val remote: AuthRemoteDataSource = mockk()

    /** 시작 상태는 이 값을 세팅해서 만든다 — 콜드스타트 = 하이드레이션 첫 방출. */
    private val persisted = MutableStateFlow<StoredSession?>(null)

    /**
     * `signOut`의 폐기 실패 분기가 `Log.w`를 부르는데 유닛 테스트 android.jar 스텁은 던진다 —
     * 모듈 전체의 `isReturnDefaultValues`를 켜지 않고 이 심볼만 잠재운다.
     */
    @Before
    fun stubAndroidLog() {
        mockkStatic(Log::class)
        every { Log.w(any<String>(), any<String>()) } returns 0
    }

    @After
    fun unstubAndroidLog() {
        unmockkStatic(Log::class)
    }

    @Before
    fun setUp() {
        every { prefs.session } returns persisted
        coEvery { prefs.updateSession(any()) } answers { persisted.value = firstArg() }
        coEvery { prefs.clear() } answers { persisted.value = null }
    }

    /**
     * unconfined라 하이드레이션 수집이 호출 스레드에서 즉시 돈다 — 생성자가 돌아온 시점에
     * 콜드스타트가 끝나 있고, 이후 [persisted] 세팅도 그 자리에서 반영된다. `backgroundScope`의
     * 기본 디스패처는 전경이 대기할 때만 돌아 `advanceUntilIdle()`로도 첫 방출을 끌어낼 수 없다
     * (Job은 그대로 써서 테스트 종료 시 수집이 취소되게 둔다).
     *
     * 하이드레이션은 생성이 아니라 [TokenManager.start]가 건다 — 컴포지션 루트가 부르는 그 지점을
     * 여기서도 그대로 지난다.
     */
    private fun TestScope.tokenManager(): TokenManager = TokenManager(
        cache = cache,
        prefs = prefs,
        remote = remote,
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
    fun `refresh - 응답에 한쪽 토큰만 오면 커밋하지 않고 강제 로그아웃`() = runTest {
        persisted.value = storedSession(accessToken = STALE_ACCESS, refreshToken = OLD_REFRESH)
        val manager = tokenManager()
        coEvery { remote.refresh(any()) } returns tokens(refresh = null)

        // persist()의 require를 여기서 앞당기지 않으면 OkHttp Authenticator 안에서 던져
        // 인증 실패가 아니라 크래시가 된다.
        assertThat(manager.refreshBlocking(STALE_ACCESS)).isNull()

        assertThat(cache.token()).isNull()
        coVerify(exactly = 1) { prefs.clear() }
    }

    @Test
    fun `signOut - 영속 사본을 먼저 비운다`() = runTest {
        // 뒤집히면 prefs.clear()가 던져도 캐시는 이미 비어 로그아웃이 성공한 것처럼 보이고,
        // 파일에 남은 토큰을 다음 콜드스타트가 되살린다.
        persisted.value = storedSession(refreshToken = OLD_REFRESH)
        val manager = tokenManager()
        var cacheAtPersistClear: String? = null
        coEvery { prefs.clear() } answers {
            cacheAtPersistClear = cache.refreshToken()
            persisted.value = null
        }

        manager.forgetSession()

        assertThat(cacheAtPersistClear).isEqualTo(OLD_REFRESH)
        assertThat(cache.refreshToken()).isNull()
    }

    @Test
    fun `signOut - 호출 스코프가 걷혀도 로컬 clear를 끝낸다`() = runTest {
        // clear가 인증 게이트를 뒤집어 호출자 스코프를 걷어낸다 — 취소 가능한 자리면 자기가
        // 유발한 전환에 자신이 잘려 토큰만 남은 반쪽 상태가 된다.
        persisted.value = storedSession(refreshToken = OLD_REFRESH)
        val manager = tokenManager()
        coEvery { remote.logout(any()) } returns Unit
        val job = Job()
        var finished = false
        coEvery { prefs.clear() } coAnswers {
            job.cancel()
            currentCoroutineContext().ensureActive()
            persisted.value = null
            finished = true
        }

        CoroutineScope(UnconfinedTestDispatcher(testScheduler) + job)
            .launch { manager.signOut() }

        assertThat(finished).isTrue()
    }

    @Test
    fun `refresh - 세션이 없으면 계정 데이터를 건드리지 않는다`() = runTest {
        // 미인증 요청의 401(로그인 교환 자체 등)도 여기 닿는다 — 지울 세션이 없는데 이름·온보딩
        // 상태만 날리면 로그인 실패가 기존 계정 상태를 파괴한다.
        val manager = tokenManager()

        assertThat(manager.refreshBlocking(STALE_ACCESS)).isNull()

        coVerify(exactly = 0) { prefs.clear() }
    }

    @Test
    fun `signOut - 로컬을 먼저 비우고 붙잡아 둔 토큰으로 서버 세션을 폐기한다`() = runTest {
        persisted.value = storedSession(refreshToken = OLD_REFRESH)
        val manager = tokenManager()
        coEvery { remote.logout(any()) } returns Unit

        manager.signOut()

        // 폐기를 기다렸다 비우면 사용자가 네트워크 왕복이 끝날 때까지 로그아웃되지 않는다.
        coVerifyOrder {
            prefs.clear()
            remote.logout(RefreshRequestDto(OLD_REFRESH))
        }
        // clear 뒤엔 캐시가 비므로, 폐기가 옛 토큰을 쓰려면 미리 붙잡아 둔 값이어야 한다.
        assertThat(cache.token()).isNull()
        assertThat(cache.authState.value).isEqualTo(AuthState.Unauthenticated)
    }

    @Test
    fun `signOut - 폐기가 실패해도 로컬은 비운다`() = runTest {
        persisted.value = storedSession(refreshToken = OLD_REFRESH)
        val manager = tokenManager()
        coEvery { remote.logout(any()) } throws IOException("offline")

        manager.signOut()

        // 서버에 닿지 못했다고 로그인 상태로 남기면 오프라인에서 로그아웃을 할 수 없다.
        assertThat(cache.refreshToken()).isNull()
        coVerify(exactly = 1) { prefs.clear() }
    }

    @Test
    fun `signOut - 폐기가 응답하지 않아도 로그아웃은 즉시 끝난다`() = runTest {
        persisted.value = storedSession(refreshToken = OLD_REFRESH)
        val manager = tokenManager()
        coEvery { remote.logout(any()) } coAnswers { awaitCancellation() }

        // 폐기가 임계 경로에 있으면 이 호출이 여기서 멈춘다 — 실기기에서 관측된 로그아웃 지연.
        manager.signOut()

        coVerify(exactly = 1) { prefs.clear() }
        assertThat(cache.refreshToken()).isNull()
        assertThat(cache.authState.value).isEqualTo(AuthState.Unauthenticated)
    }

    @Test
    fun `signOut - 저장된 토큰이 없으면 네트워크 없이 비운다`() = runTest {
        val manager = tokenManager()

        manager.signOut()

        coVerify(exactly = 0) { remote.logout(any()) }
        coVerify(exactly = 1) { prefs.clear() }
    }

    @Test
    fun `persist - 영속 사본보다 인메모리 스냅샷을 먼저 쓴다`() = runTest {
        val manager = tokenManager()
        var memoryAtPersist: String? = null
        coEvery { prefs.updateSession(any()) } answers {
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
        coVerify(exactly = 0) { prefs.updateSession(any()) }
    }

    @Test
    fun `persist - refresh 토큰이 비면 던지고 아무것도 커밋하지 않는다`() = runTest {
        val manager = tokenManager()
        // access만 있는 세션은 만료 즉시 되살릴 방법이 없다 — 저장하면 조용히 죽은 세션이 된다.
        val thrown = runCatching { manager.persist(AuthTokens(NEW_ACCESS, "")) }.exceptionOrNull()

        assertThat(thrown).isInstanceOf(IllegalArgumentException::class.java)
        assertThat(cache.token()).isNull()
        coVerify(exactly = 0) { prefs.updateSession(any()) }
    }

    @Test
    fun `refresh - 실패하면 메모리와 계정 prefs를 모두 비우고 null`() = runTest {
        persisted.value = storedSession(accessToken = STALE_ACCESS, refreshToken = OLD_REFRESH)
        val manager = tokenManager()
        coEvery { remote.refresh(any()) } throws IllegalStateException("refresh rejected")

        assertThat(manager.refreshBlocking(STALE_ACCESS)).isNull()

        assertThat(cache.token()).isNull()
        assertThat(cache.authState.value).isEqualTo(AuthState.Unauthenticated)
        // 이름·온보딩 상태가 남으면 다음 사용자가 이전 사용자 것을 물려받는다.
        coVerify(exactly = 1) { prefs.clear() }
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
        coVerify(exactly = 0) { prefs.clear() }
    }

    @Test
    fun `refresh - 응답에 userId가 없으면 저장된 값을 승계한다`() = runTest {
        persisted.value = storedSession(
            accessToken = STALE_ACCESS,
            refreshToken = OLD_REFRESH,
            userId = USER_ID,
        )
        val manager = tokenManager()
        // dev flavor의 test-login 세션은 userId를 모른 채 저장된다 — 부재는 "모른다"이지 "없다"가 아니다.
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
            prefs = prefs,
            remote = remote,
            scope = backgroundScope + UnconfinedTestDispatcher(testScheduler),
        )

        assertThat(cache.authState.value).isEqualTo(AuthState.Loading)
        assertThat(manager.userId.value).isNull()

        manager.start()

        assertThat(cache.authState.value).isEqualTo(AuthState.Authenticated)
    }

    @Test
    fun `start는 두 번 불러도 수집을 한 번만 건다`() = runTest {
        val manager = tokenManager()

        manager.start()
        persisted.value = storedSession(userId = USER_ID)

        // 중복 수집이면 같은 방출을 두 번 처리한다 — 캐시 쓰기가 두 번 나간다.
        assertThat(manager.userId.value).isEqualTo(USER_ID)
        verify(exactly = 1) { prefs.session }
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
    fun `외부 clear는 스냅샷과 계측 신원을 함께 비운다`() = runTest {
        persisted.value = storedSession(userId = USER_ID)
        val manager = tokenManager()

        // 설정 화면 로그아웃·계정 삭제가 지나는 경로 — 계정 prefs를 비우는 것이 전부다.
        persisted.value = null

        assertThat(cache.token()).isNull()
        assertThat(cache.authState.value).isEqualTo(AuthState.Unauthenticated)
        // 남으면 로그아웃한 기기의 이후 이벤트가 이전 사용자 세그먼트에 계속 잡힌다.
        assertThat(manager.userId.value).isNull()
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

        assertThat(manager.ensureGuestSession().getOrNull()).isFalse()

        coVerify(exactly = 0) { remote.guest(any()) }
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
            prefs = prefs,
            remote = remote,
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
        every { prefs.session } returns flow { throw IllegalStateException("store unreadable") }
        val manager = TokenManager(
            cache = cache,
            prefs = prefs,
            remote = remote,
            scope = backgroundScope + UnconfinedTestDispatcher(testScheduler),
        )

        assertThat(manager.ensureGuestSession().isFailure).isTrue()

        coVerify(exactly = 0) { remote.guest(any()) }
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

        // 사용자 문구로의 번역은 feature:login의 Repository 한 곳이 맡는다 — 여기선 그대로 싣는다.
        assertThat(failed.exceptionOrNull()).isInstanceOf(IOException::class.java)
        assertThat(cache.refreshToken()).isNull()
        assertThat(cache.authState.value).isEqualTo(AuthState.Unauthenticated)
        coVerify(exactly = 0) { prefs.updateSession(any()) }

        coEvery { remote.guest(any()) } returns tokens()
        assertThat(manager.ensureGuestSession().getOrNull()).isTrue()
        coVerify(exactly = 2) { remote.guest(any()) }
    }

    @Test
    fun `guest - 응답에 한쪽 토큰만 오면 커밋하지 않고 실패한다`() = runTest {
        val manager = tokenManager()
        coEvery { remote.guest(any()) } returns tokens(refresh = null)

        // access만 있는 세션은 만료 즉시 되살릴 방법이 없다 — 저장하면 조용히 죽은 세션이 된다.
        assertThat(manager.ensureGuestSession().isFailure).isTrue()

        assertThat(cache.token()).isNull()
        coVerify(exactly = 0) { prefs.updateSession(any()) }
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

    private fun persistedSession(): StoredSession {
        val written = slot<StoredSession>()
        coVerify { prefs.updateSession(capture(written)) }
        return written.captured
    }

    private fun storedSession(
        accessToken: String = NEW_ACCESS,
        refreshToken: String = NEW_REFRESH,
        userId: String? = null,
    ): StoredSession = StoredSession(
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

        const val STALE_ACCESS = "access-stale"
        const val NEW_ACCESS = "access-new"
        const val OLD_REFRESH = "refresh-old"
        const val NEW_REFRESH = "refresh-new"

        const val USER_ID = "9b1deb4d-3b7d-4bad-9bdd-2b0d7b3dcb6d"
    }
}
