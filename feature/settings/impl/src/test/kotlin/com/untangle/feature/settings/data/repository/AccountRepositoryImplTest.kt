package com.untangle.feature.settings.data.repository

import android.util.Log
import com.google.common.truth.Truth.assertThat
import com.untangle.core.auth.TokenManager
import com.untangle.core.network.error.HttpResponseException
import com.untangle.core.network.error.HttpResponseStatus
import com.untangle.feature.settings.data.remote.datasource.AccountRemoteDataSource
import io.mockk.Runs
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import java.io.IOException
import kotlin.coroutines.cancellation.CancellationException

/**
 * 실패 계열(HTTP/오프라인/기타)에선 서버 계정이 살아 있어, 세션을 버리면 등록된 삭제가 기기만 비워 복구
 * 수단이 사라진다.
 */
class AccountRepositoryImplTest {

    private val remote: AccountRemoteDataSource = mockk()
    private val tokenManager: TokenManager = mockk(relaxed = true)
    private val repo = AccountRepositoryImpl(remote, tokenManager)

    /**
     * 실패 분기는 `Log.w`를 부르는데 유닛 테스트 android.jar 스텁은 던진다 — 모듈 전체의
     * `isReturnDefaultValues`를 켜지 않고 이 심볼만 잠재운다(다른 android API는 계속 시끄럽게).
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

    @Test
    fun `deleteAccount returns true and forgets the session after the server deletes the account`() = runTest {
        coEvery { remote.deleteAccount() } just Runs

        assertThat(repo.deleteAccount()).isTrue()

        coVerify(exactly = 1) { tokenManager.forgetSession(accountDeleted = true) }
    }

    @Test
    fun `deleteAccount reports local cleanup failure`() = runTest {
        // 서버 계정은 이미 사라진 뒤라 되돌릴 수 없다 — 예외가 호출자까지 올라가 크래시가 되어선 안 된다.
        coEvery { remote.deleteAccount() } just Runs
        coEvery { tokenManager.forgetSession(accountDeleted = true) } throws IOException("disk full")

        assertThat(repo.deleteAccount()).isFalse()
    }

    @Test
    fun `pending local cleanup retries without another server delete`() = runTest {
        coEvery { tokenManager.retryDeletedAccountCleanup() } returns true

        assertThat(repo.deleteAccount()).isTrue()

        coVerify(exactly = 0) { remote.deleteAccount() }
        coVerify(exactly = 0) { tokenManager.forgetSession(accountDeleted = true) }
    }

    @Test
    fun `unconfirmed cleanup still requires successful server deletion`() = runTest {
        coEvery { tokenManager.retryDeletedAccountCleanup() } returns false
        coEvery { remote.deleteAccount() } throws httpError(HttpResponseStatus.Unauthorized)

        assertThat(repo.deleteAccount()).isFalse()

        coVerify(exactly = 1) { remote.deleteAccount() }
        coVerify(exactly = 0) { tokenManager.forgetSession(any()) }
    }

    @Test
    fun `failed local retry reports failure without another server delete`() = runTest {
        coEvery { tokenManager.retryDeletedAccountCleanup() } throws IllegalStateException("wipe")

        assertThat(repo.deleteAccount()).isFalse()

        coVerify(exactly = 0) { remote.deleteAccount() }
    }

    @Test
    fun `deleteAccount returns false and keeps the session when the server rejects with an HTTP error`() = runTest {
        coEvery { remote.deleteAccount() } throws httpError(HttpResponseStatus.InternalServerError)

        assertThat(repo.deleteAccount()).isFalse()

        coVerify(exactly = 0) { tokenManager.forgetSession(accountDeleted = true) }
    }

    @Test
    fun `deleteAccount returns false and keeps the session on an offline IOException`() = runTest {
        coEvery { remote.deleteAccount() } throws IOException("offline")

        assertThat(repo.deleteAccount()).isFalse()

        coVerify(exactly = 0) { tokenManager.forgetSession(accountDeleted = true) }
    }

    @Test
    fun `deleteAccount returns false and keeps the session on any other failure`() = runTest {
        coEvery { remote.deleteAccount() } throws IllegalStateException("unexpected")

        assertThat(repo.deleteAccount()).isFalse()

        coVerify(exactly = 0) { tokenManager.forgetSession(accountDeleted = true) }
    }

    @Test
    fun `a cancellation propagates instead of being reported as a server rejection`() = runTest {
        // `false`는 "서버가 거절했다 = 로컬 무변경"이라는 뜻이다 — 서버가 이미 삭제를 처리했을 수
        // 있는 취소를 그리로 접으면 호출부가 잘못된 사실을 믿는다.
        coEvery { remote.deleteAccount() } throws CancellationException("entry torn down")

        val thrown = runCatching { repo.deleteAccount() }.exceptionOrNull()

        assertThat(thrown).isInstanceOf(CancellationException::class.java)
        coVerify(exactly = 0) { tokenManager.forgetSession(accountDeleted = true) }
    }

    private fun httpError(
        status: HttpResponseStatus,
        rawCode: Int = status.code,
    ): HttpResponseException = HttpResponseException(
        status = status,
        rawCode = rawCode,
        errorRequestUrl = "https://api.example/api/v1/me",
        msg = "boom",
        cause = null,
    )
}
