package com.untangle.feature.login.data.repository

import com.google.common.truth.Truth.assertThat
import com.untangle.core.analytics.attribution.api.AttributionTracker
import com.untangle.core.analytics.crash.api.CrashReporter
import com.untangle.core.analytics.event.api.AnalyticsHelper
import com.untangle.core.auth.AuthTokens
import com.untangle.core.auth.TokenManager
import com.untangle.core.network.error.HttpResponseException
import com.untangle.core.network.error.HttpResponseStatus
import com.untangle.feature.login.domain.model.LoginFailure
import com.untangle.feature.login.domain.model.LoginFailureReason
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.coVerifyOrder
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.io.IOException

/**
 * 이 계층이 지키는 것은 둘이다: 세션이 실제로 발급됐을 때만 계측한다는 것과, 예외를 도메인 실패로
 * 번역하는 지점이 여기 하나뿐이라는 것.
 */
class LoginRepositoryImplTest {

    private val tokenManager: TokenManager = mockk(relaxed = true)
    private val devSession: TestLogin = mockk(relaxed = true)
    private val analytics: AnalyticsHelper = mockk(relaxed = true)
    private val attributionTracker: AttributionTracker = mockk(relaxed = true)
    private val sampleTaskSeeder: SampleTaskSeeder = mockk(relaxed = true)
    private val crashReporter: CrashReporter = mockk(relaxed = true)

    private val repo = LoginRepositoryImpl(
        tokenManager,
        devSession,
        analytics,
        attributionTracker,
        sampleTaskSeeder,
        crashReporter,
    )

    @Test
    fun `startGuestSession - 설명용 할 일을 발급 전에 넣는다`() = runTest {
        coEvery { tokenManager.ensureGuestSession() } returns Result.success(true)

        repo.startGuestSession()

        coVerifyOrder {
            sampleTaskSeeder.seed()
            tokenManager.ensureGuestSession()
        }
    }

    @Test
    fun `startGuestSession - 시드가 실패해도 발급하고 실패를 보고한다`() = runTest {
        val boom = IllegalStateException("seed")
        coEvery { sampleTaskSeeder.seed() } throws boom
        coEvery { tokenManager.ensureGuestSession() } returns Result.success(true)

        assertThat(repo.startGuestSession().isSuccess).isTrue()

        coVerify(exactly = 1) { tokenManager.ensureGuestSession() }
        verify(exactly = 1) { crashReporter.recordException(boom) }
    }

    @Test
    fun `startGuestSession - 새 세션이 발급되면(true) method=guest로 1회 기록된다`() = runTest {
        coEvery { tokenManager.ensureGuestSession() } returns Result.success(true)

        assertThat(repo.startGuestSession().isSuccess).isTrue()

        verify(exactly = 1) { analytics.logEvent(EVENT_LOGIN_COMPLETED, mapOf("method" to "guest")) }
        verify(exactly = 1) { attributionTracker.trackSignUp("guest") }
    }

    @Test
    fun `startGuestSession - 저장된 세션이 있어 호출되지 않으면(false) 계측하지 않는다`() = runTest {
        coEvery { tokenManager.ensureGuestSession() } returns Result.success(false)

        assertThat(repo.startGuestSession().isSuccess).isTrue()

        verify(exactly = 0) { analytics.logEvent(EVENT_LOGIN_COMPLETED, any()) }
        verify(exactly = 0) { attributionTracker.trackSignUp(any()) }
    }

    @Test
    fun `startGuestSession - 429는 rate_limited로 번역된다`() = runTest {
        coEvery { tokenManager.ensureGuestSession() } returns
            Result.failure(httpError(HttpResponseStatus.TooManyRequests))

        assertThat(repo.startGuestSession().failure().reason).isEqualTo(LoginFailureReason.RATE_LIMITED)
    }

    @Test
    fun `startGuestSession - IOException은 offline으로 번역된다`() = runTest {
        coEvery { tokenManager.ensureGuestSession() } returns Result.failure(IOException("offline"))

        assertThat(repo.startGuestSession().failure().reason).isEqualTo(LoginFailureReason.OFFLINE)
    }

    @Test
    fun `startGuestSession - 422는 validation으로 번역된다`() = runTest {
        coEvery { tokenManager.ensureGuestSession() } returns
            Result.failure(httpError(HttpResponseStatus.UnprocessableEntity))

        assertThat(repo.startGuestSession().failure().reason).isEqualTo(LoginFailureReason.VALIDATION)
    }

    @Test
    fun `startGuestSession - 5xx는 server로 번역된다`() = runTest {
        coEvery { tokenManager.ensureGuestSession() } returns
            Result.failure(httpError(HttpResponseStatus.InternalServerError))

        assertThat(repo.startGuestSession().failure().reason).isEqualTo(LoginFailureReason.SERVER)
    }

    @Test
    fun `startGuestSession - 분류되지 않은 HTTP는 problem body의 detail을 서버 사유로 싣는다`() = runTest {
        // 이 폴백이 유일하게 서버의 구체적 사유를 전달한다 — 깨지면 사용자는 원인을 알 수 없는
        // 일반 오류 문구만 본다.
        coEvery { tokenManager.ensureGuestSession() } returns Result.failure(
            httpError(
                HttpResponseStatus.BadRequest,
                body = """{"type":"about:blank","title":"Bad Request","status":400,"detail":"기기당 계정 수를 초과했습니다"}""",
            ),
        )

        val failure = repo.startGuestSession().failure()

        assertThat(failure.reason).isEqualTo(LoginFailureReason.UNKNOWN)
        assertThat(failure.serverDetail).isEqualTo("기기당 계정 수를 초과했습니다")
    }

    @Test
    fun `startDevSession - 토큰을 받으면 커밋 후 method=dev로 1회 기록된다`() = runTest {
        val tokens = AuthTokens(accessToken = "a", refreshToken = "r", userId = "u")
        coEvery { devSession.attempt() } returns tokens

        assertThat(repo.startDevSession().isSuccess).isTrue()

        coVerify(exactly = 1) { tokenManager.persist(tokens) }
        verify(exactly = 1) { analytics.logEvent(EVENT_LOGIN_COMPLETED, mapOf("method" to "dev")) }
        // 내부 계정이 광고 전환으로 집계되면 안 된다 — dev 경로는 어트리뷰션을 부르지 않는다.
        verify(exactly = 0) { attributionTracker.trackSignUp(any()) }
        // 개발 계정은 서버에 할 일이 이미 있을 수 있다.
        coVerify(exactly = 0) { sampleTaskSeeder.seed() }
    }

    @Test
    fun `startDevSession - seam이 null을 주면 dev_unavailable이고 계측하지 않는다`() = runTest {
        coEvery { devSession.attempt() } returns null

        assertThat(repo.startDevSession().failure().reason)
            .isEqualTo(LoginFailureReason.DEV_UNAVAILABLE)

        verify(exactly = 0) { analytics.logEvent(EVENT_LOGIN_COMPLETED, any()) }
    }

    private fun Result<Unit>.failure(): LoginFailure =
        exceptionOrNull() as LoginFailure

    private fun httpError(
        status: HttpResponseStatus,
        body: String? = null,
    ): HttpResponseException = HttpResponseException(
        status = status,
        rawCode = status.code,
        errorRequestUrl = "https://api.example/api/v1/auth/guest",
        msg = "boom",
        // 에러 본문은 cause의 message로 운반된다(core:network 계약).
        cause = body?.let { IllegalStateException(it) },
    )

    private companion object {
        const val EVENT_LOGIN_COMPLETED = "login_completed"
    }
}
