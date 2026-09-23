package com.untangle.feature.sync

import android.content.Context
import com.google.common.truth.Truth.assertThat
import com.untangle.core.auth.AuthState
import com.untangle.core.auth.TokenManager
import com.untangle.core.database.dao.TaskSyncStateDao
import com.untangle.core.datastore.user.UserPreferencesDataSource
import com.untangle.feature.sync.data.SyncRunResult
import com.untangle.feature.sync.data.TaskSyncEngine
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Test

class TaskSyncTest {

    private val engine = mockk<TaskSyncEngine>(relaxed = true)
    private val tokenManager = mockk<TokenManager>(relaxed = true)
    private val prefs = mockk<UserPreferencesDataSource>(relaxed = true)
    private val syncStateDao = mockk<TaskSyncStateDao>(relaxed = true)

    @Test
    fun overlappingSignalsDoNotStartTwoRuns() = runTest(StandardTestDispatcher()) {
        val sync = taskSync(account = ACCOUNT, lastAccount = ACCOUNT)
        coEvery { engine.runOnce() } coAnswers {
            delay(1_000)
            SyncRunResult.Completed(applied = 0, sent = 0, held = 0)
        }

        launch { sync.runIfIdle() }
        launch { sync.runIfIdle() }
        launch { sync.runIfIdle() }

        testScheduler.advanceUntilIdle()

        // 겹친 두 실행이 같은 행을 동시에 보내면 하나가 다른 하나의 revision 을 낡게 만들어
        // 412 를 자기 자신에게 낸다.
        coVerify(exactly = 1) { engine.runOnce() }
    }

    @Test
    fun aSignalDuringHydrationWaitsForTheVerdictInsteadOfBeingDropped() = runTest(StandardTestDispatcher()) {
        val auth = MutableStateFlow<AuthState>(AuthState.Loading)
        val sync = taskSync(account = ACCOUNT, lastAccount = ACCOUNT, authFlow = auth)

        launch { sync.runIfIdle() }
        testScheduler.advanceUntilIdle()

        // 콜드 스타트의 첫 전면 진입은 하이드레이션이 끝나기 전에 온다. 그 빈 상태를 로그아웃으로
        // 읽고 돌아가면 앱 시작 신호가 통째로 사라진다.
        coVerify(exactly = 0) { engine.runOnce() }

        auth.value = AuthState.Authenticated
        testScheduler.advanceUntilIdle()

        coVerify(exactly = 1) { engine.runOnce() }
    }

    @Test
    fun aSignalDuringHydrationEndsWithoutARunWhenTheVerdictIsUnauthenticated() = runTest(StandardTestDispatcher()) {
        val auth = MutableStateFlow<AuthState>(AuthState.Loading)
        val sync = taskSync(account = ACCOUNT, lastAccount = ACCOUNT, authFlow = auth)

        launch { sync.runIfIdle() }
        testScheduler.advanceUntilIdle()
        auth.value = AuthState.Unauthenticated
        testScheduler.advanceUntilIdle()

        coVerify(exactly = 0) { engine.runOnce() }
    }

    @Test
    fun theRunIsSkippedWhenThereIsNoAccountYet() = runTest {
        val sync = taskSync(account = null, lastAccount = null)

        sync.runIfIdle()

        coVerify(exactly = 0) { engine.runOnce() }
    }

    @Test
    fun aDifferentAccountClearsTheSyncStateBeforeTheRunButKeepsTheTaskRows() = runTest {
        val sync = taskSync(account = ACCOUNT, lastAccount = OTHER_ACCOUNT)

        sync.runIfIdle()

        // 이전 계정의 revision 을 새 계정에 보내면 그 행은 영영 올라가지 못한다.
        coVerify(exactly = 1) { syncStateDao.deleteAll() }
        coVerify(exactly = 1) { engine.runOnce() }
    }

    @Test
    fun theFirstRunOnThisDeviceDoesNotCountAsAnAccountMismatch() = runTest {
        val sync = taskSync(account = ACCOUNT, lastAccount = null)

        sync.runIfIdle()

        coVerify(exactly = 0) { syncStateDao.deleteAll() }
        coVerify(exactly = 1) { prefs.markTaskSyncSuccess(ACCOUNT, any()) }
    }

    @Test
    fun anAccountChangeDuringTheRunDiscardsTheResultInsteadOfRecordingSuccess() = runTest {
        val account = MutableStateFlow<String?>(ACCOUNT)
        val sync = taskSync(account = ACCOUNT, lastAccount = ACCOUNT, accountFlow = account)
        coEvery { engine.runOnce() } coAnswers {
            account.value = OTHER_ACCOUNT
            SyncRunResult.Completed(applied = 1, sent = 1, held = 0)
        }

        sync.runIfIdle()

        // 요청을 보낸 계정과 결과를 적는 계정이 같아야 한다.
        coVerify(exactly = 0) { prefs.markTaskSyncSuccess(any(), any()) }
        coVerify(exactly = 1) { syncStateDao.deleteAll() }
    }

    @Test
    fun aFailedRunRecordsNoSuccessTimeAndTheNextSignalRunsAgain() = runTest {
        val sync = taskSync(account = ACCOUNT, lastAccount = ACCOUNT)
        coEvery { engine.runOnce() } returns SyncRunResult.Unreachable

        sync.runIfIdle()
        sync.runIfIdle()

        // 실패한 실행은 그 자리에서 다시 시도하지 않고 다음 신호를 기다린다. 미전송 상태는 그대로다.
        coVerify(exactly = 0) { prefs.markTaskSyncSuccess(any(), any()) }
        coVerify(exactly = 2) { engine.runOnce() }
    }

    @Test
    fun anAuthenticationFailureRecordsNoSuccessTime() = runTest {
        val sync = taskSync(account = ACCOUNT, lastAccount = ACCOUNT)
        coEvery { engine.runOnce() } returns SyncRunResult.Unauthenticated

        sync.runIfIdle()

        coVerify(exactly = 0) { prefs.markTaskSyncSuccess(any(), any()) }
    }

    private fun CoroutineScope.taskSync(
        account: String?,
        lastAccount: String?,
        authFlow: MutableStateFlow<AuthState> = MutableStateFlow(AuthState.Authenticated),
        accountFlow: MutableStateFlow<String?> = MutableStateFlow(account),
    ): TaskSync {
        every { tokenManager.authState } returns authFlow
        every { tokenManager.userId } returns accountFlow
        every { prefs.lastSyncedAccountId } returns flowOf(lastAccount)
        coEvery { engine.runOnce() } returns SyncRunResult.Completed(0, 0, 0)
        return TaskSync(
            engine = engine,
            tokenManager = tokenManager,
            prefs = prefs,
            syncStateDao = syncStateDao,
            context = mockk<Context>(relaxed = true),
            scope = this,
        )
    }

    private companion object {
        const val ACCOUNT = "11111111-1111-4111-8111-111111111111"
        const val OTHER_ACCOUNT = "22222222-2222-4222-8222-222222222222"
    }
}
