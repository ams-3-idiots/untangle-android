package com.untangle.feature.settings.data.repository

import android.util.Log
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.google.common.truth.Truth.assertThat
import com.untangle.core.auth.TokenManager
import com.untangle.core.database.dao.FocusRecordDao
import com.untangle.core.database.dao.TaskDao
import com.untangle.core.datastore.user.StoredSession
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException
import kotlin.coroutines.cancellation.CancellationException

/**
 * 세션 clear를 관찰한 app이 Activity task를 새로 열어 이 화면과 그 스코프를 걷어내므로 Room 데이터부터 지운다.
 * 실패 계열(HTTP/오프라인/기타)에선 서버 계정이 살아 있어, 기기만 비우면 복구 수단이 사라진다.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class AccountRepositoryImplTest {

    private val remote: AccountRemoteDataSource = mockk()
    private val taskDao: TaskDao = mockk(relaxed = true)
    private val focusRecordDao: FocusRecordDao = mockk(relaxed = true)
    private val tokenManager: TokenManager = mockk(relaxed = true)
    private val userPreferences: UserPreferencesDataSource = mockk(relaxed = true)
    private val repo = AccountRepositoryImpl(remote, taskDao, focusRecordDao, tokenManager, userPreferences)

    @get:Rule
    val tempFolder = TemporaryFolder()

    private var storeScope: CoroutineScope? = null

    /**
     * 실패 분기는 `Log.w`를 부르는데 유닛 테스트 android.jar 스텁은 던진다 — 모듈 전체의
     * `isReturnDefaultValues`를 켜지 않고 이 심볼만 잠재운다(다른 android API는 계속 시끄럽게).
     */
    @Before
    fun stubAndroidLog() {
        mockkStatic(Log::class)
        every { Log.w(any<String>(), any<String>(), any<Throwable>()) } returns 0
    }

    @After
    fun unstubAndroidLog() {
        unmockkStatic(Log::class)
        storeScope?.cancel()
    }

    @Test
    fun `deleteAccount returns true and wipes tasks, the feedback prompt, then the session, in that order`() = runTest {
        coEvery { remote.deleteAccount() } just Runs

        assertThat(repo.deleteAccount()).isTrue()

        // prefs를 직접 비우면 인메모리 토큰이 남아 삭제된 계정의 Bearer가 계속 붙는다.
        coVerifyOrder {
            taskDao.deleteAll()
            userPreferences.clearFeedbackPrompt()
            userPreferences.clearPlanAnytimeCollapsed()
            userPreferences.clearTodoDoneHidden()
            tokenManager.forgetSession()
        }
    }

    @Test
    fun `deleteAccount empties both feedback prompt keys while leaving the stored session to the token manager`() = runTest {
        val scope = CoroutineScope(Dispatchers.IO + SupervisorJob()).also { storeScope = it }
        val dataStore = PreferenceDataStoreFactory.create(scope = scope) { File(tempFolder.root, "user.preferences_pb") }
        val store = UserPreferencesDataSource(dataStore)
        dataStore.edit {
            it[stringPreferencesKey("accessToken")] = "access-1"
            it[stringPreferencesKey("refreshToken")] = "refresh-1"
            it[stringPreferencesKey("userId")] = "user-1"
        }
        store.setFeedbackPromptDay("2026-10-05")
        store.setFeedbackPromptClosed()
        coEvery { remote.deleteAccount() } just Runs

        assertThat(
            AccountRepositoryImpl(remote, taskDao, focusRecordDao, tokenManager, store).deleteAccount(),
        ).isTrue()

        assertThat(store.feedbackPromptDay.first()).isNull()
        assertThat(store.feedbackPromptClosed.first()).isFalse()
        assertThat(store.legacySession())
            .isEqualTo(StoredSession(accessToken = "access-1", refreshToken = "refresh-1", userId = "user-1"))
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
        // 하고(특히 세션 clear 뒤 Activity task 재시작), 예외가 호출자까지 올라가 크래시가 되어선 안 된다.
        coEvery { remote.deleteAccount() } just Runs
        coEvery { taskDao.deleteAll() } throws IllegalStateException("db is gone")

        assertThat(repo.deleteAccount()).isTrue()

        coVerify(exactly = 1) { tokenManager.forgetSession() }
    }

    @Test
    fun `the local wipe finishes both steps even when the scope is cancelled mid-way`() = runTest {
        // 실제 순서를 모사한다: 세션 clear 뒤 app이 Activity task를 새로 열면 이 화면의 엔트리와
        // 그 스코프가 사라져, 취소 가능한 자리면 남은 단계가 잘린다. 서버 계정은 이미 없다.
        coEvery { remote.deleteAccount() } just Runs
        val completed = mutableListOf<String>()
        val job = Job()
        coEvery { taskDao.deleteAll() } coAnswers {
            job.cancel()
            completed += "tasks"
        }
        // 취소를 관측하는 지점 — 실제 `DataStore.edit`도 취소된 스코프에서 곧바로 던진다.
        coEvery { tokenManager.forgetSession() } coAnswers {
            currentCoroutineContext().ensureActive()
            completed += "session"
        }

        CoroutineScope(UnconfinedTestDispatcher(testScheduler) + job)
            .launch { repo.deleteAccount() }

        assertThat(completed).containsExactly("tasks", "session").inOrder()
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

    private fun assertLocalDataUntouched() {
        coVerify(exactly = 0) { taskDao.deleteAll() }
        coVerify(exactly = 0) { userPreferences.clearFeedbackPrompt() }
        coVerify(exactly = 0) { userPreferences.clearPlanAnytimeCollapsed() }
        coVerify(exactly = 0) { userPreferences.clearTodoDoneHidden() }
        coVerify(exactly = 0) { tokenManager.forgetSession() }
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
