package com.untangle.feature.login.data.repository

import com.google.common.truth.Truth.assertThat
import com.untangle.core.analytics.event.api.AnalyticsHelper
import com.untangle.core.auth.AuthTokens
import com.untangle.core.common.ui.UiText
import com.untangle.core.auth.TokenManager
import com.untangle.core.network.error.HttpResponseException
import com.untangle.core.network.error.HttpResponseStatus
import com.untangle.feature.login.data.remote.datasource.LoginRemoteDataSource
import com.untangle.feature.login.data.remote.dto.LoginRequestDto
import com.untangle.feature.login.data.remote.dto.LoginResponseDto
import com.untangle.feature.login.domain.model.LoginFailure
import com.untangle.feature.login.domain.model.LoginFailureReason
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.io.IOException

/**
 * 이 계층이 지키는 것은 둘이다: 교환 결과를 **토큰 모듈에만** 넘긴다는 것과, 예외를 도메인 실패로
 * 번역하는 지점이 여기 하나뿐이라는 것.
 *
 * 유닛 테스트에서 `R.string.*`은 전부 `0`이라 문구로는 분기를 구분할 수 없다 —
 * [LoginFailureReason]으로 단언한다.
 */
class LoginRepositoryImplTest {

    private val remote: LoginRemoteDataSource = mockk()
    private val tokenManager: TokenManager = mockk(relaxed = true)
    private val testLoginSeam: TestLogin = mockk()
    private val analytics: AnalyticsHelper = mockk(relaxed = true)

    private val repo = LoginRepositoryImpl(remote, tokenManager, testLoginSeam, analytics)

    @Test
    fun `loginWithGoogle - 교환 결과를 토큰 모듈에 넘기고 method=google을 찍는다`() = runTest {
        coEvery { remote.login(any()) } returns response()

        assertThat(repo.loginWithGoogle(ID_TOKEN).isSuccess).isTrue()

        val committed = slot<AuthTokens>()
        coVerify(exactly = 1) { tokenManager.persist(capture(committed)) }
        assertThat(committed.captured.accessToken).isEqualTo(ACCESS)
        assertThat(committed.captured.userId).isEqualTo(USER_ID)
        verify(exactly = 1) { analytics.logEvent(EVENT_LOGIN_COMPLETED, mapOf("method" to "google")) }
    }

    @Test
    fun `loginWithGoogle - provider와 기기 정보를 실어 보낸다`() = runTest {
        val body = slot<LoginRequestDto>()
        coEvery { remote.login(capture(body)) } returns response()

        repo.loginWithGoogle(ID_TOKEN)

        assertThat(body.captured.provider).isEqualTo("GOOGLE")
        assertThat(body.captured.idToken).isEqualTo(ID_TOKEN)
        assertThat(body.captured.deviceInfo).isNotEmpty()
    }

    @Test
    fun `loginWithGoogle - 한쪽 토큰만 온 응답은 커밋하지 않고 실패한다`() = runTest {
        // 커밋하면 게이트는 인증됐다고 판단하는데 이후 모든 요청이 401을 받는다.
        coEvery { remote.login(any()) } returns response(refresh = null)

        val failure = repo.loginWithGoogle(ID_TOKEN).failure()

        assertThat(failure.reason).isEqualTo(LoginFailureReason.UNKNOWN)
        coVerify(exactly = 0) { tokenManager.persist(any()) }
        verify(exactly = 0) { analytics.logEvent(EVENT_LOGIN_COMPLETED, any()) }
    }

    @Test
    fun `loginWithGoogle - 401은 invalid_token으로 번역된다`() = runTest {
        coEvery { remote.login(any()) } throws httpError(HttpResponseStatus.Unauthorized)

        assertThat(repo.loginWithGoogle(ID_TOKEN).failure().reason)
            .isEqualTo(LoginFailureReason.INVALID_TOKEN)
    }

    @Test
    fun `loginWithGoogle - 5xx는 server로 번역된다`() = runTest {
        coEvery { remote.login(any()) } throws httpError(HttpResponseStatus.InternalServerError)

        assertThat(repo.loginWithGoogle(ID_TOKEN).failure().reason)
            .isEqualTo(LoginFailureReason.SERVER)
    }

    @Test
    fun `loginWithGoogle - IOException은 offline으로 번역된다`() = runTest {
        coEvery { remote.login(any()) } throws IOException("offline")

        assertThat(repo.loginWithGoogle(ID_TOKEN).failure().reason)
            .isEqualTo(LoginFailureReason.OFFLINE)
    }

    @Test
    fun `loginWithGoogle - 422는 validation으로 번역된다`() = runTest {
        coEvery { remote.login(any()) } throws httpError(HttpResponseStatus.UnprocessableEntity)

        assertThat(repo.loginWithGoogle(ID_TOKEN).failure().reason)
            .isEqualTo(LoginFailureReason.VALIDATION)
    }

    @Test
    fun `loginWithGoogle - 분류되지 않은 HTTP는 problem body의 detail을 사용자 문구로 쓴다`() = runTest {
        // 공유 `HttpErrorType` seam이 사라진 뒤 이 폴백이 유일하게 서버의 구체적 사유를 전달한다 —
        // 깨지면 사용자는 원인을 알 수 없는 일반 오류 문구만 본다.
        coEvery { remote.login(any()) } throws httpError(
            HttpResponseStatus.BadRequest,
            body = """{"type":"about:blank","title":"Bad Request","status":400,"detail":"이미 탈퇴한 계정입니다"}""",
        )

        val failure = repo.loginWithGoogle(ID_TOKEN).failure()

        assertThat(failure.reason).isEqualTo(LoginFailureReason.UNKNOWN)
        assertThat(failure.userMessage).isEqualTo(UiText.Raw("이미 탈퇴한 계정입니다"))
    }

    @Test
    fun `testLogin - seam이 토큰을 주면 커밋하고 method=dev를 찍는다`() = runTest {
        coEvery { testLoginSeam.attempt() } returns AuthTokens(ACCESS, REFRESH)

        assertThat(repo.testLogin().isSuccess).isTrue()

        coVerify(exactly = 1) { tokenManager.persist(AuthTokens(ACCESS, REFRESH)) }
        verify(exactly = 1) { analytics.logEvent(EVENT_LOGIN_COMPLETED, mapOf("method" to "dev")) }
    }

    @Test
    fun `testLogin - seam이 null이면 dev_unavailable 실패이고 커밋하지 않는다`() = runTest {
        coEvery { testLoginSeam.attempt() } returns null

        assertThat(repo.testLogin().failure().reason).isEqualTo(LoginFailureReason.DEV_UNAVAILABLE)
        coVerify(exactly = 0) { tokenManager.persist(any()) }
    }

    @Test
    fun `isTestLoginAvailable - seam의 값을 그대로 노출한다`() {
        every { testLoginSeam.isAvailable } returns false

        // prod 바인딩이 false라 버튼이 존재할 수 없다는 것을 이 통로가 보장한다.
        assertThat(repo.isTestLoginAvailable).isFalse()
    }

    @Test
    fun `startGuestSession - 새 세션이 발급되면(true) method=guest로 1회 기록된다`() = runTest {
        coEvery { tokenManager.ensureGuestSession() } returns Result.success(true)

        assertThat(repo.startGuestSession().isSuccess).isTrue()

        verify(exactly = 1) { analytics.logEvent(EVENT_LOGIN_COMPLETED, mapOf("method" to "guest")) }
    }

    @Test
    fun `startGuestSession - 저장된 세션이 있어 호출되지 않으면(false) 계측하지 않는다`() = runTest {
        coEvery { tokenManager.ensureGuestSession() } returns Result.success(false)

        assertThat(repo.startGuestSession().isSuccess).isTrue()

        verify(exactly = 0) { analytics.logEvent(EVENT_LOGIN_COMPLETED, any()) }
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

    private fun Result<Unit>.failure(): LoginFailure =
        exceptionOrNull() as LoginFailure

    private fun response(
        access: String? = ACCESS,
        refresh: String? = REFRESH,
        userId: String? = USER_ID,
    ) = LoginResponseDto(accessToken = access, refreshToken = refresh, userId = userId)

    private fun httpError(
        status: HttpResponseStatus,
        body: String? = null,
    ): HttpResponseException = HttpResponseException(
        status = status,
        rawCode = status.code,
        errorRequestUrl = "https://api.example/api/v1/auth/login",
        msg = "boom",
        // 에러 본문은 cause의 message로 운반된다(core:network 계약).
        cause = body?.let { IllegalStateException(it) },
    )

    private companion object {
        const val EVENT_LOGIN_COMPLETED = "login_completed"
        const val ID_TOKEN = "google-id-token"
        const val ACCESS = "access-new"
        const val REFRESH = "refresh-new"
        const val USER_ID = "9b1deb4d-3b7d-4bad-9bdd-2b0d7b3dcb6d"
    }
}
