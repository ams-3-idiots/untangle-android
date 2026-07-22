package com.untangle.feature.settings.data.repository

import android.util.Log
import com.google.common.truth.Truth.assertThat
import com.untangle.core.database.dao.TaskDao
import com.untangle.core.datastore.session.SessionPreferencesDataSource
import com.untangle.core.datastore.user.UserPreferencesDataSource
import com.untangle.core.network.error.HttpResponseException
import com.untangle.core.network.error.HttpResponseStatus
import com.untangle.feature.settings.data.remote.datasource.AccountRemoteDataSource
import io.mockk.Runs
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.coVerifyOrder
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

/**
 * Tier 3 — `data/repository/AccountRepositoryImpl.kt` (remote seam + local datasources mocked).
 * Covers the two properties that matter for account deletion (#150):
 *
 *  - on a 204 success the local wipe runs **in order** (tasks → session → user prefs — clearing
 *    the session last means the login gate flips only once, after the data is already gone),
 *  - on **every** failure family (HTTP / offline / other) nothing local is touched: the account
 *    still exists server-side, so a device-only wipe would strand the user.
 */
class AccountRepositoryImplTest {

    private val remote: AccountRemoteDataSource = mockk()
    private val taskDao: TaskDao = mockk(relaxed = true)
    private val sessionPreferences: SessionPreferencesDataSource = mockk(relaxed = true)
    private val userPreferences: UserPreferencesDataSource = mockk(relaxed = true)
    private val repo = AccountRepositoryImpl(remote, taskDao, sessionPreferences, userPreferences)

    /**
     * The failure branches call `android.util.Log.w`, which the unit-test `android.jar` stubs to
     * throw. Stub it here rather than flipping the module-wide `unitTests.isReturnDefaultValues`
     * switch — this keeps every *other* android API in these tests loud instead of silently
     * returning defaults.
     */
    @Before
    fun stubAndroidLog() {
        mockkStatic(Log::class)
        every { Log.w(any<String>(), any<String>(), any<Throwable>()) } returns 0
    }

    @After
    fun unstubAndroidLog() {
        unmockkStatic(Log::class)
    }

    @Test
    fun `deleteAccount returns true and wipes tasks then session then user prefs, in that order`() = runTest {
        coEvery { remote.deleteAccount() } just Runs

        assertThat(repo.deleteAccount()).isTrue()

        coVerifyOrder {
            taskDao.deleteAll()
            sessionPreferences.clear()
            userPreferences.clear()
        }
    }

    @Test
    fun `deleteAccount returns false and keeps local data when the server rejects with an HTTP error`() = runTest {
        coEvery { remote.deleteAccount() } throws httpError(HttpResponseStatus.InternalServerError)

        assertThat(repo.deleteAccount()).isFalse()

        assertLocalDataUntouched()
    }

    @Test
    fun `deleteAccount returns false and keeps local data on an offline IOException`() = runTest {
        coEvery { remote.deleteAccount() } throws IOException("offline")

        assertThat(repo.deleteAccount()).isFalse()

        assertLocalDataUntouched()
    }

    @Test
    fun `deleteAccount returns false and keeps local data on any other failure`() = runTest {
        coEvery { remote.deleteAccount() } throws IllegalStateException("unexpected")

        assertThat(repo.deleteAccount()).isFalse()

        assertLocalDataUntouched()
    }

    @Test
    fun `deleteAccount still clears the session and returns true when the local task wipe fails`() = runTest {
        // 서버 계정은 이미 사라진 뒤라 되돌릴 수 없다: 한 단계가 실패해도 나머지 정리는 계속돼야
        // 하고(특히 세션 clear = 로그인 게이트 복귀), 예외가 호출자까지 올라가 크래시가 되어선 안 된다.
        coEvery { remote.deleteAccount() } just Runs
        coEvery { taskDao.deleteAll() } throws IllegalStateException("db is gone")

        assertThat(repo.deleteAccount()).isTrue()

        coVerify(exactly = 1) { sessionPreferences.clear() }
        coVerify(exactly = 1) { userPreferences.clear() }
    }

    /** No failure family may wipe anything on device. */
    private fun assertLocalDataUntouched() {
        coVerify(exactly = 0) { taskDao.deleteAll() }
        coVerify(exactly = 0) { sessionPreferences.clear() }
        coVerify(exactly = 0) { userPreferences.clear() }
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
