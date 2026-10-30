package com.untangle.feature.settings.data.repository

import com.google.common.truth.Truth.assertThat
import com.untangle.core.auth.TokenManager
import com.untangle.core.network.error.HttpResponseException
import com.untangle.core.network.error.HttpResponseStatus
import com.untangle.feature.settings.data.remote.datasource.AccountRemoteDataSource
import io.mockk.Runs
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.coVerifyOrder
import io.mockk.just
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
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

    @Test
    fun `deleteAccount forgets the session after the server deletes the account`() = runTest {
        coEvery { remote.deleteAccount() } just Runs

        repo.deleteAccount()

        coVerify(exactly = 1) { tokenManager.forgetSession(accountDeleted = true) }
    }

    @Test
    fun `deleteAccount runs the server-side preparation before the server deletes the account`() = runTest {
        coEvery { remote.deleteAccount() } just Runs

        repo.deleteAccount()

        coVerifyOrder {
            tokenManager.prepareAccountDeletion()
            remote.deleteAccount()
            tokenManager.forgetSession(accountDeleted = true)
        }
    }

    @Test
    fun `deleteAccount reports local cleanup failure`() = runTest {
        // 서버 계정은 이미 사라진 뒤라 되돌릴 수 없다 — 성공으로 보고하면 다음 시도가 정리를 이어 가지 못한다.
        coEvery { remote.deleteAccount() } just Runs
        coEvery { tokenManager.forgetSession(accountDeleted = true) } throws IOException("disk full")

        assertThat(runCatching { repo.deleteAccount() }.isFailure).isTrue()
    }

    @Test
    fun `pending local cleanup retries without another server delete`() = runTest {
        coEvery { tokenManager.retryDeletedAccountCleanup() } returns true

        repo.deleteAccount()

        coVerify(exactly = 0) { remote.deleteAccount() }
        coVerify(exactly = 0) { tokenManager.forgetSession(accountDeleted = true) }
    }

    @Test
    fun `unconfirmed cleanup still requires successful server deletion`() = runTest {
        coEvery { tokenManager.retryDeletedAccountCleanup() } returns false
        coEvery { remote.deleteAccount() } throws httpError(HttpResponseStatus.Unauthorized)

        assertThat(runCatching { repo.deleteAccount() }.isFailure).isTrue()

        coVerify(exactly = 1) { remote.deleteAccount() }
        coVerify(exactly = 0) { tokenManager.forgetSession(any()) }
    }

    @Test
    fun `failed local retry reports failure without another server delete`() = runTest {
        coEvery { tokenManager.retryDeletedAccountCleanup() } throws IllegalStateException("wipe")

        assertThat(runCatching { repo.deleteAccount() }.isFailure).isTrue()

        coVerify(exactly = 0) { remote.deleteAccount() }
    }

    @Test
    fun `deleteAccount throws and keeps the session when the server rejects with an HTTP error`() = runTest {
        coEvery { remote.deleteAccount() } throws httpError(HttpResponseStatus.InternalServerError)

        assertThat(runCatching { repo.deleteAccount() }.isFailure).isTrue()

        coVerify(exactly = 0) { tokenManager.forgetSession(accountDeleted = true) }
    }

    @Test
    fun `deleteAccount throws and keeps the session on an offline IOException`() = runTest {
        coEvery { remote.deleteAccount() } throws IOException("offline")

        assertThat(runCatching { repo.deleteAccount() }.isFailure).isTrue()

        coVerify(exactly = 0) { tokenManager.forgetSession(accountDeleted = true) }
    }

    @Test
    fun `deleteAccount throws and keeps the session on any other failure`() = runTest {
        coEvery { remote.deleteAccount() } throws IllegalStateException("unexpected")

        assertThat(runCatching { repo.deleteAccount() }.isFailure).isTrue()

        coVerify(exactly = 0) { tokenManager.forgetSession(accountDeleted = true) }
    }

    @Test
    fun `a cancellation propagates instead of being reported as a server rejection`() = runTest {
        // 서버가 이미 삭제를 처리했을 수 있는 취소를 실패로 접으면 호출부가 "로컬 무변경"이라는
        // 잘못된 사실을 믿는다.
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
