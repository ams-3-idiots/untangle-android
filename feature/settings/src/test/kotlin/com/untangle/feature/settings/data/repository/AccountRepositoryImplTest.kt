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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import java.io.IOException
import kotlin.coroutines.cancellation.CancellationException

/**
 * Tier 3 — `data/repository/AccountRepositoryImpl.kt` (remote seam + local datasources mocked).
 * Covers the two properties that matter for account deletion (#150):
 *
 *  - on a 204 success the local wipe runs **in order** (tasks → session → user prefs — clearing
 *    the session last means the login gate flips only once, after the data is already gone),
 *  - on **every** failure family (HTTP / offline / other) nothing local is touched: the account
 *    still exists server-side, so a device-only wipe would strand the user,
 *  - 취소는 실패로 접히지 않고(서버가 이미 처리했을 수 있다), 취소 신호가 와도 wipe는 끝난다.
 *
 * 로그아웃(§3-A seam)도 같은 로컬 clear 계열이라 여기서 함께 고정한다 — 순서만 다르고
 * (세션 → user prefs) 취소 내성·개별 실패 격리·예외 미전파는 wipe와 같은 이유로 같다.
 */
@OptIn(ExperimentalCoroutinesApi::class)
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

    @Test
    fun `the local wipe finishes all three steps even when the scope is cancelled mid-way`() = runTest {
        // 실제 순서를 모사한다: 세션 clear가 로그인 게이트를 뒤집으면 이 화면의 엔트리와 그
        // 스코프가 사라져, 취소 가능한 자리면 남은 단계가 잘린다. 서버 계정은 이미 없다.
        coEvery { remote.deleteAccount() } just Runs
        val completed = mutableListOf<String>()
        val job = Job()
        coEvery { taskDao.deleteAll() } coAnswers {
            job.cancel()
            completed += "tasks"
        }
        // 취소를 관측하는 지점 — 실제 `DataStore.edit`도 취소된 스코프에서 곧바로 던진다.
        coEvery { sessionPreferences.clear() } coAnswers {
            currentCoroutineContext().ensureActive()
            completed += "session"
        }
        coEvery { userPreferences.clear() } coAnswers {
            currentCoroutineContext().ensureActive()
            completed += "user"
        }

        CoroutineScope(UnconfinedTestDispatcher(testScheduler) + job)
            .launch { repo.deleteAccount() }

        assertThat(completed).containsExactly("tasks", "session", "user").inOrder()
    }

    @Test
    fun `a cancellation propagates instead of being reported as a server rejection`() = runTest {
        // `false`는 "서버가 거절했다 = 로컬 무변경"이라는 뜻이다 — 서버가 이미 삭제를 처리했을 수
        // 있는 취소를 그리로 접으면 호출부가 잘못된 사실을 믿는다.
        coEvery { remote.deleteAccount() } throws CancellationException("entry torn down")

        val thrown = runCatching { repo.deleteAccount() }.exceptionOrNull()

        assertThat(thrown).isInstanceOf(CancellationException::class.java)
        assertLocalDataUntouched()
    }

    @Test
    fun `로그아웃은 세션을 먼저 비우고 이름을 비운다`() = runTest {
        repo.logout()

        // 역순이면 "인증됨 ∧ 이름 없음" 창이 생겨 게이트가 온보딩 화면을 스쳐 지나간다.
        coVerifyOrder {
            sessionPreferences.clear()
            userPreferences.clear()
        }
    }

    @Test
    fun `로그아웃은 세션 clear가 실패해도 이름을 비운다`() = runTest {
        coEvery { sessionPreferences.clear() } throws IOException("prefs corrupt")

        repo.logout()

        coVerify(exactly = 1) { userPreferences.clear() }
    }

    @Test
    fun `로그아웃 실패는 호출부로 던져지지 않는다`() = runTest {
        // prefs 쓰기는 손상·IO로 던진다. 잡지 않으면 사용자는 로그인된 채로 앱이 죽는다.
        coEvery { sessionPreferences.clear() } throws IOException("prefs corrupt")
        coEvery { userPreferences.clear() } throws IOException("prefs corrupt")

        val thrown = runCatching { repo.logout() }.exceptionOrNull()

        assertThat(thrown).isNull()
    }

    @Test
    fun `로그아웃은 세션 clear가 스코프를 걷어내도 이름 정리를 끝낸다`() = runTest {
        // 실제 순서: 세션 clear → 게이트가 로그인 화면으로 → 이 엔트리와 그 스코프가 사라진다.
        val job = Job()
        var userCleared = false
        coEvery { sessionPreferences.clear() } coAnswers { job.cancel() }
        // 취소를 관측하는 지점 — 실제 `DataStore.edit`도 취소된 스코프에서 곧바로 던진다.
        coEvery { userPreferences.clear() } coAnswers {
            currentCoroutineContext().ensureActive()
            userCleared = true
        }

        CoroutineScope(UnconfinedTestDispatcher(testScheduler) + job)
            .launch { repo.logout() }

        assertThat(userCleared).isTrue()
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
