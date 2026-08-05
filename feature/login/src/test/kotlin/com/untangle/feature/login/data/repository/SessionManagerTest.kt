package com.untangle.feature.login.data.repository

import com.google.common.truth.Truth.assertThat
import com.untangle.core.analytics.event.api.AnalyticsHelper
import com.untangle.core.analytics.replay.api.SessionRecorder
import com.untangle.core.datastore.session.SessionPreferencesDataSource
import com.untangle.core.datastore.session.StoredSession
import com.untangle.core.datastore.user.UserPreferencesDataSource
import com.untangle.feature.login.data.remote.datasource.LoginRemoteDataSource
import com.untangle.feature.login.data.remote.dto.RefreshRequestDto
import com.untangle.feature.login.data.remote.dto.TokenResponseDto
import com.untangle.feature.login.domain.model.LoginState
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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.plus
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.Before
import org.junit.Test
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.coroutines.cancellation.CancellationException

/**
 * Tier 3 — [SessionManager], the **single owner of token lifecycle**. Everything here is a
 * correctness property of that ownership rather than a value check: a wrong branch does not look
 * wrong on screen, it logs a real user out or double-spends a one-shot refresh token.
 *
 * 두 사본(인메모리 스냅샷 + 영속 prefs)이 함께 움직이므로 [store]는 실체를 쓰고 prefs는 [persisted]
 * StateFlow를 감싼 mock으로 둔다 — `update`/`clear`가 그 흐름에 되먹임되어 프로덕션의 DataStore
 * 왕복(쓰면 collect로 되돌아옴)이 그대로 재현된다.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SessionManagerTest {

    private val store = InMemorySessionStore()
    private val prefs: SessionPreferencesDataSource = mockk(relaxed = true)
    private val userPrefs: UserPreferencesDataSource = mockk(relaxed = true)
    private val remote: LoginRemoteDataSource = mockk()
    private val autoLogin: StartupAutoLogin = mockk()
    private val devLoginSeam: DevLogin = mockk()
    private val analytics: AnalyticsHelper = mockk(relaxed = true)
    private val sessionRecorder: SessionRecorder = mockk(relaxed = true)

    /** 영속 사본 대역. 시작 상태는 이 값을 세팅해서 만든다(콜드스타트 = 하이드레이션 첫 방출). */
    private val persisted = MutableStateFlow<StoredSession?>(null)

    @Before
    fun setUp() {
        every { prefs.session } returns persisted
        coEvery { prefs.update(any()) } answers { persisted.value = firstArg() }
        coEvery { prefs.clear() } answers { persisted.value = null }
        coEvery { autoLogin.attempt() } returns null
    }

    /**
     * 하이드레이션 수집을 테스트가 쥔 스코프에 태운다 — 프로덕션의 `Dispatchers.Default`로는 첫
     * 방출 시점을 제어할 수 없어 아래 불변식이 전부 타이밍에 좌우된다.
     *
     * 디스패처가 unconfined라 수집이 **호출 스레드에서 즉시** 돈다: 생성자가 돌아온 시점에
     * 콜드스타트 하이드레이션이 끝나 있고, 이후 [persisted]에 값을 넣으면 그 자리에서 반영된다.
     * (`backgroundScope`의 기본 디스패처는 전경 작업이 대기할 때만 돌아 `advanceUntilIdle()`로도
     * 첫 방출을 끌어낼 수 없다. Job은 그대로 써서 테스트 종료 시 수집이 취소되게 둔다.)
     */
    private fun TestScope.sessionManager(): SessionManager = SessionManager(
        store = store,
        prefs = prefs,
        userPrefs = userPrefs,
        remote = remote,
        autoLogin = autoLogin,
        devLoginSeam = devLoginSeam,
        analytics = analytics,
        sessionRecorder = sessionRecorder,
        scope = backgroundScope + UnconfinedTestDispatcher(testScheduler),
    )

    // ---- single-flight: 소비된 refresh 토큰을 두 번 쓰지 않는다 ----------------------------------

    @Test
    fun `refresh - 다른 호출이 이미 회전했으면 네트워크 없이 그 토큰을 쓴다`() = runTest {
        persisted.value = storedSession(accessToken = NEW_ACCESS, refreshToken = NEW_REFRESH)
        val manager = sessionManager()

        // 401을 받은 요청이 들고 있던 토큰(stale)과 현재 토큰이 다르다 = 이미 누가 회전시켰다.
        assertThat(manager.refresh(STALE_ACCESS)).isEqualTo(NEW_ACCESS)

        coVerify(exactly = 0) { remote.refresh(any()) }
    }

    @Test
    fun `refresh - 아직 아무도 회전하지 않았으면 실제로 교체한다`() = runTest {
        // 대조군: 위 단축 평가가 "항상 재사용"으로 무너지면 회전 자체가 사라진다.
        persisted.value = storedSession(accessToken = STALE_ACCESS, refreshToken = OLD_REFRESH)
        val manager = sessionManager()
        coEvery { remote.refresh(any()) } returns tokens()

        assertThat(manager.refresh(STALE_ACCESS)).isEqualTo(NEW_ACCESS)

        coVerify(exactly = 1) { remote.refresh(RefreshRequestDto(OLD_REFRESH)) }
    }

    @Test
    fun `refresh - 동시 401 두 건이 refresh를 한 번만 부른다`() = runTest {
        persisted.value = storedSession(accessToken = STALE_ACCESS, refreshToken = OLD_REFRESH)
        val manager = sessionManager()
        val firstCallEntered = CountDownLatch(1)
        val releaseNetwork = CompletableDeferred<Unit>()
        coEvery { remote.refresh(any()) } coAnswers {
            firstCallEntered.countDown()
            releaseNetwork.await()
            tokens()
        }

        // 실제 스레드로 겹친다 — 프로덕션에서도 OkHttp Authenticator 스레드가 blocking 호출한다.
        val first = async(Dispatchers.IO) { manager.refresh(STALE_ACCESS) }
        // 첫 호출이 네트워크에 들어간 뒤에야 두 번째를 겹친다. 못 들어갔다면 겹침 자체가 성립하지
        // 않으므로 무한 대기 대신 여기서 실패한다.
        val entered = withContext(Dispatchers.IO) {
            firstCallEntered.await(OVERLAP_TIMEOUT_SEC, TimeUnit.SECONDS)
        }
        assertThat(entered).isTrue()
        val second = async(Dispatchers.IO) { manager.refresh(STALE_ACCESS) }
        releaseNetwork.complete(Unit)

        assertThat(first.await()).isEqualTo(NEW_ACCESS)
        assertThat(second.await()).isEqualTo(NEW_ACCESS)
        // 두 번째가 다시 나가면 소비된 refresh 토큰을 재사용하는 셈이라, 서버가 도난으로 보고
        // 정상 사용자를 로그아웃시킨다.
        coVerify(exactly = 1) { remote.refresh(any()) }
    }

    // ---- rotation: 두 토큰을 함께, 메모리를 먼저 --------------------------------------------------

    @Test
    fun `refresh - 회전은 access·refresh 두 토큰을 모두 교체한다`() = runTest {
        persisted.value = storedSession(accessToken = STALE_ACCESS, refreshToken = OLD_REFRESH)
        val manager = sessionManager()
        coEvery { remote.refresh(any()) } returns tokens()

        manager.refresh(STALE_ACCESS)

        assertThat(store.accessToken()).isEqualTo(NEW_ACCESS)
        // refresh 토큰을 안 바꾸면 다음 401이 이미 소비된 토큰으로 나간다(rotation 서버 계약).
        assertThat(store.refreshToken()).isEqualTo(NEW_REFRESH)
        assertThat(persistedSession().refreshToken).isEqualTo(NEW_REFRESH)
    }

    @Test
    fun `persist - 영속 사본보다 인메모리 스냅샷을 먼저 쓴다`() = runTest {
        val manager = sessionManager()
        var memoryAtPersist: String? = null
        coEvery { prefs.update(any()) } answers {
            memoryAtPersist = store.accessToken()
            persisted.value = firstArg()
        }
        coEvery { remote.login(any()) } returns tokens()

        manager.login(ID_TOKEN)

        // 순서가 뒤집히면 로그인 직후 나가는 요청이 아직 비어 있는 스냅샷을 읽는다.
        assertThat(memoryAtPersist).isEqualTo(NEW_ACCESS)
    }

    // ---- method 게이트: rotation은 로그인이 아니다 -----------------------------------------------

    @Test
    fun `login - login_completed를 method=google로 찍는다`() = runTest {
        val manager = sessionManager()
        coEvery { remote.login(any()) } returns tokens()

        manager.login(ID_TOKEN)

        verify(exactly = 1) { analytics.logEvent(EVENT_LOGIN_COMPLETED, mapOf("method" to "google")) }
    }

    @Test
    fun `devLogin - login_completed를 method=dev로 찍는다`() = runTest {
        val manager = sessionManager()
        coEvery { devLoginSeam.attempt() } returns tokens()

        assertThat(manager.devLogin()).isTrue()

        verify(exactly = 1) { analytics.logEvent(EVENT_LOGIN_COMPLETED, mapOf("method" to "dev")) }
    }

    @Test
    fun `refresh - rotation은 login_completed를 찍지 않는다`() = runTest {
        persisted.value = storedSession(accessToken = STALE_ACCESS, refreshToken = OLD_REFRESH)
        val manager = sessionManager()
        coEvery { remote.refresh(any()) } returns tokens()

        manager.refresh(STALE_ACCESS)

        // 무조건 찍으면 401을 많이 받는 사용자일수록 여러 번 로그인한 것으로 집계된다.
        verify(exactly = 0) { analytics.logEvent(EVENT_LOGIN_COMPLETED, any()) }
    }

    // ---- 빈 토큰 거부: 반쪽 세션을 커밋하지 않는다 ------------------------------------------------

    @Test
    fun `login - access 토큰이 비면 던지고 아무것도 커밋하지 않는다`() = runTest {
        val manager = sessionManager()
        coEvery { remote.login(any()) } returns tokens(access = "   ")

        val thrown = runCatching { manager.login(ID_TOKEN) }.exceptionOrNull()

        assertThat(thrown).isInstanceOf(IllegalStateException::class.java)
        assertThat(store.accessToken()).isNull()
        coVerify(exactly = 0) { prefs.update(any()) }
        verify(exactly = 0) { analytics.logEvent(EVENT_LOGIN_COMPLETED, any()) }
    }

    @Test
    fun `login - refresh 토큰이 없으면 던지고 아무것도 커밋하지 않는다`() = runTest {
        val manager = sessionManager()
        // access만 있는 세션은 만료 즉시 되살릴 방법이 없다 — 저장하면 조용히 죽은 세션이 된다.
        coEvery { remote.login(any()) } returns tokens(refresh = null)

        val thrown = runCatching { manager.login(ID_TOKEN) }.exceptionOrNull()

        assertThat(thrown).isInstanceOf(IllegalStateException::class.java)
        assertThat(store.accessToken()).isNull()
        coVerify(exactly = 0) { prefs.update(any()) }
    }

    // ---- 강제 로그아웃: 두 사본과 user prefs를 함께 비운다 ----------------------------------------

    @Test
    fun `refresh - 실패하면 메모리·세션·user prefs를 모두 비우고 null`() = runTest {
        persisted.value = storedSession(accessToken = STALE_ACCESS, refreshToken = OLD_REFRESH)
        val manager = sessionManager()
        coEvery { remote.refresh(any()) } throws IllegalStateException("refresh rejected")

        assertThat(manager.refresh(STALE_ACCESS)).isNull()

        assertThat(store.accessToken()).isNull()
        assertThat(store.loginState.value).isEqualTo(LoginState.Unauthenticated)
        coVerify(exactly = 1) { prefs.clear() }
        // 남으면 다음 사용자가 이전 사용자의 이름·온보딩 상태를 물려받는다.
        coVerify(exactly = 1) { userPrefs.clear() }
    }

    @Test
    fun `refresh - 저장된 refresh 토큰이 없으면 네트워크 없이 강제 로그아웃`() = runTest {
        val manager = sessionManager()

        assertThat(manager.refresh(STALE_ACCESS)).isNull()

        coVerify(exactly = 0) { remote.refresh(any()) }
        coVerify(exactly = 1) { prefs.clear() }
        coVerify(exactly = 1) { userPrefs.clear() }
    }

    @Test
    fun `refresh - 취소는 강제 로그아웃이 아니다`() = runTest {
        persisted.value = storedSession(accessToken = STALE_ACCESS, refreshToken = OLD_REFRESH)
        val manager = sessionManager()
        coEvery { remote.refresh(any()) } throws CancellationException("scope gone")

        val thrown = runCatching { manager.refresh(STALE_ACCESS) }.exceptionOrNull()

        // 취소를 실패로 접으면 서버가 거절한 적도 없는데 세션이 지워져 정상 사용자가 쫓겨난다.
        assertThat(thrown).isInstanceOf(CancellationException::class.java)
        assertThat(store.refreshToken()).isEqualTo(OLD_REFRESH)
        coVerify(exactly = 0) { prefs.clear() }
        coVerify(exactly = 0) { userPrefs.clear() }
    }

    @Test
    fun `logout - 원격 revoke가 실패해도 로컬은 항상 비운다`() = runTest {
        persisted.value = storedSession()
        val manager = sessionManager()
        coEvery { remote.logout(any()) } throws IOException("offline")

        manager.logout()

        // 서버에 닿지 못했다고 로그인 상태로 남기면 사용자가 로그아웃을 할 수 없다.
        assertThat(store.refreshToken()).isNull()
        coVerify(exactly = 1) { prefs.clear() }
        coVerify(exactly = 1) { userPrefs.clear() }
    }

    // ---- userId 승계: 세션 도중 익명이 되지 않는다 ------------------------------------------------

    @Test
    fun `refresh - 응답에 userId가 없으면 저장된 값을 승계한다`() = runTest {
        persisted.value = storedSession(
            accessToken = STALE_ACCESS,
            refreshToken = OLD_REFRESH,
            userId = USER_ID,
        )
        val manager = sessionManager()
        // 서버 스키마상 refresh 응답엔 userId가 없다 — 부재는 "모른다"이지 "없다"가 아니다.
        coEvery { remote.refresh(any()) } returns tokens(userId = null)

        manager.refresh(STALE_ACCESS)

        assertThat(persistedSession().userId).isEqualTo(USER_ID)
        assertThat(store.userId()).isEqualTo(USER_ID)
    }

    @Test
    fun `login - 응답의 userId가 계측 신원이 된다`() = runTest {
        val manager = sessionManager()
        coEvery { remote.login(any()) } returns tokens(userId = USER_ID)

        manager.login(ID_TOKEN)

        assertThat(persistedSession().userId).isEqualTo(USER_ID)
        verify { analytics.setUserId(USER_ID) }
        // 이벤트와 세션 리플레이를 잇는 유일한 키라 한쪽만 세팅되면 조인이 성립하지 않는다.
        verify { sessionRecorder.setUserId(USER_ID) }
    }

    @Test
    fun `login - 계측 신원을 user property로도 싣는다`() = runTest {
        val manager = sessionManager()
        coEvery { remote.login(any()) } returns tokens(userId = USER_ID)

        manager.login(ID_TOKEN)

        // GA4 표준 리포트는 user_id를 측정기준으로 주지 않는다 — 이 property가 없으면 콘솔에서
        // 사용자 단위로 쪼갤 수 없다.
        verify { analytics.setUserProperty(PROP_APP_USER_ID, USER_ID) }
    }

    @Test
    fun `저장된 userId가 없으면 user property를 건드리지 않는다`() = runTest {
        // dev test-login 세션 — 세션은 있는데 식별자가 없다.
        persisted.value = storedSession(userId = null)

        sessionManager()

        // 여기서 지우면 "익명"이 "로그아웃"과 구분되지 않는다.
        verify(exactly = 0) { analytics.setUserProperty(any(), any()) }
    }

    // ---- 콜드스타트 하이드레이션 -------------------------------------------------------------------

    @Test
    fun `콜드스타트 - 첫 방출이 인메모리 스냅샷과 계측 신원을 세운다`() = runTest {
        persisted.value = storedSession(userId = USER_ID)

        sessionManager()

        assertThat(store.accessToken()).isEqualTo(NEW_ACCESS)
        assertThat(store.loginState.value).isEqualTo(LoginState.Authenticated)
        // 여기가 빠지면 재실행 후 모든 이벤트가 익명으로 나간다.
        verify { analytics.setUserId(USER_ID) }
        verify { sessionRecorder.setUserId(USER_ID) }
    }

    @Test
    fun `외부 clear는 스냅샷과 계측 신원을 함께 비운다`() = runTest {
        persisted.value = storedSession(userId = USER_ID)
        sessionManager()

        // 설정 화면 로그아웃·계정 삭제가 지나는 경로 — 세션 스토어를 비우는 것이 전부다.
        persisted.value = null

        assertThat(store.accessToken()).isNull()
        assertThat(store.loginState.value).isEqualTo(LoginState.Unauthenticated)
        verify { analytics.setUserId(null) }
        verify { sessionRecorder.setUserId(null) }
    }

    @Test
    fun `외부 clear는 user property도 함께 비운다`() = runTest {
        persisted.value = storedSession(userId = USER_ID)
        sessionManager()

        persisted.value = null

        // 남으면 로그아웃한 기기의 이후 이벤트가 이전 사용자 세그먼트에 계속 잡힌다.
        verify { analytics.setUserProperty(PROP_APP_USER_ID, null) }
    }

    // ---- debug 우회: 첫 방출에만 무장한다 ----------------------------------------------------------

    @Test
    fun `첫 방출이 비어 있으면 우회 세션을 커밋한다`() = runTest {
        coEvery { autoLogin.attempt() } returns tokens()

        sessionManager()

        assertThat(store.accessToken()).isEqualTo(NEW_ACCESS)
        verify(exactly = 1) { analytics.logEvent(EVENT_LOGIN_COMPLETED, mapOf("method" to "auto")) }
    }

    @Test
    fun `콜드스타트에 세션이 있으면 우회는 무장하지 않는다`() = runTest {
        persisted.value = storedSession()
        sessionManager()

        persisted.value = null

        // 무장한 채로 남으면 로그아웃이 곧바로 자동 재로그인으로 되돌아가 앱을 나갈 수 없다.
        coVerify(exactly = 0) { autoLogin.attempt() }
        assertThat(store.accessToken()).isNull()
    }

    @Test
    fun `우회는 실패해도 이후 방출에서 다시 시도하지 않는다`() = runTest {
        coEvery { autoLogin.attempt() } returns null
        sessionManager()

        persisted.value = storedSession()
        persisted.value = null

        // 프로세스당 1회 — 그래야 로그아웃 후 로그인 화면에 머문다.
        coVerify(exactly = 1) { autoLogin.attempt() }
    }

    // ---- fixtures -------------------------------------------------------------------------------

    private fun persistedSession(): StoredSession {
        val written = slot<StoredSession>()
        coVerify { prefs.update(capture(written)) }
        return written.captured
    }

    private fun storedSession(
        accessToken: String = NEW_ACCESS,
        refreshToken: String = NEW_REFRESH,
        userId: String? = null,
    ): StoredSession = StoredSession(
        accessToken = accessToken,
        refreshToken = refreshToken,
        expiresAtEpochSec = 0L,
        userId = userId,
    )

    private fun tokens(
        access: String? = NEW_ACCESS,
        refresh: String? = NEW_REFRESH,
        userId: String? = null,
    ): TokenResponseDto = TokenResponseDto(
        accessToken = access,
        refreshToken = refresh,
        expiresInSeconds = 1800,
        userId = userId,
    )

    private companion object {
        /** 겹침이 성립하지 않을 때 테스트가 매달리지 않게 하는 상한(정상 경로는 즉시 통과). */
        const val OVERLAP_TIMEOUT_SEC = 5L

        const val EVENT_LOGIN_COMPLETED = "login_completed"
        const val PROP_APP_USER_ID = "app_user_id"
        const val ID_TOKEN = "google-id-token"
        const val STALE_ACCESS = "access-stale"
        const val NEW_ACCESS = "access-new"
        const val OLD_REFRESH = "refresh-old"
        const val NEW_REFRESH = "refresh-new"

        /** 합성 UUID — `analyticsUserId`의 형태 검증을 통과해야 계측 신원이 세워진다. */
        const val USER_ID = "9b1deb4d-3b7d-4bad-9bdd-2b0d7b3dcb6d"
    }
}
