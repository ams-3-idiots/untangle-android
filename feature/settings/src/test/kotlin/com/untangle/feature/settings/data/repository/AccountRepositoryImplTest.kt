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

@OptIn(ExperimentalCoroutinesApi::class)
class AccountRepositoryImplTest {

    private val remote: AccountRemoteDataSource = mockk()
    private val taskDao: TaskDao = mockk(relaxed = true)
    private val sessionPreferences: SessionPreferencesDataSource = mockk(relaxed = true)
    private val userPreferences: UserPreferencesDataSource = mockk(relaxed = true)
    private val repo = AccountRepositoryImpl(remote, taskDao, sessionPreferences, userPreferences)

    /**
     * 유닛 테스트 `android.jar`의 `Log.w`는 던진다. 모듈 전체 `isReturnDefaultValues`를 켜는 대신
     * 이 심볼만 잠재워, 다른 android API는 계속 시끄럽게 둔다.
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
        coEvery { remote.deleteAccount() } just Runs
        coEvery { taskDao.deleteAll() } throws IllegalStateException("db is gone")

        assertThat(repo.deleteAccount()).isTrue()

        coVerify(exactly = 1) { sessionPreferences.clear() }
        coVerify(exactly = 1) { userPreferences.clear() }
    }

    @Test
    fun `the local wipe finishes all three steps even when the scope is cancelled mid-way`() = runTest {
        // 실제 순서를 모사한다 — 세션 clear가 게이트를 뒤집으면 이 화면의 엔트리와 스코프가
        // 사라져, 취소 가능한 자리면 남은 단계가 잘린다.
        coEvery { remote.deleteAccount() } just Runs
        val completed = mutableListOf<String>()
        val job = Job()
        coEvery { taskDao.deleteAll() } coAnswers {
            job.cancel()
            completed += "tasks"
        }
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
        // `false`는 "서버가 거절했다"는 뜻이다 — 서버가 이미 처리했을 수 있는 취소를 그리로
        // 접으면 호출부가 잘못된 사실을 믿는다.
        coEvery { remote.deleteAccount() } throws CancellationException("entry torn down")

        val thrown = runCatching { repo.deleteAccount() }.exceptionOrNull()

        assertThat(thrown).isInstanceOf(CancellationException::class.java)
        assertLocalDataUntouched()
    }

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
