package com.untangle.feature.settings.presentation

import android.util.Log
import androidx.lifecycle.viewModelScope
import com.google.common.truth.Truth.assertThat
import com.untangle.core.datastore.session.SessionPreferencesDataSource
import com.untangle.core.datastore.settings.SettingsPreferencesDataSource
import com.untangle.core.datastore.user.UserPreferencesDataSource
import com.untangle.feature.settings.domain.usecase.DeleteAccountUseCase
import com.untangle.feature.settings.domain.usecase.SubmitFeedbackUseCase
import io.mockk.Runs
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.coVerifyOrder
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test
import java.io.IOException

/**
 * Tier 3 — [SettingsViewModel]. 고정하는 성질은 둘이다.
 *
 * 화면 이용 기록 스위치: 저장된 값이 상태의 유일한 출처라는 것(구독으로 들어온다), 인텐트가
 * **쓰기만** 한다는 것, 그리고 쓰기가 반영되기 전까지 낙관적으로 움직이지 않는다는 것 —
 * 낙관적으로 움직이면 쓰기 실패 시 "꺼져 보이는데 실제로는 수집 중"이 된다.
 *
 * 로그아웃·계정 삭제: 로그아웃은 한쪽 clear가 실패하거나 첫 clear가 이 스코프를 걷어내도
 * 나머지 정리를 끝내고 크래시하지 않는다(안 그러면 이름·온보딩 플래그가 로그아웃을 살아남거나,
 * 사용자가 로그인된 채로 앱이 죽는다). 삭제 in-flight 중 뒤로가기는 `DELETE me` 왕복을
 * 자르므로 수용하지 않는다.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SettingsViewModelTest {

    private val submitFeedback: SubmitFeedbackUseCase = mockk()
    private val deleteAccount: DeleteAccountUseCase = mockk()
    private val sessionPreferences: SessionPreferencesDataSource = mockk(relaxed = true)
    private val userPreferences: UserPreferencesDataSource = mockk(relaxed = true)
    private val settingsPreferences: SettingsPreferencesDataSource = mockk()

    private val stored = MutableStateFlow(true)

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        every { settingsPreferences.sessionRecordingEnabled } returns stored
        coEvery { settingsPreferences.setSessionRecordingEnabled(any()) } just Runs
        // 실패 분기는 `Log.w`를 부르는데 유닛 테스트 android.jar 스텁은 던진다 — 모듈 전체의
        // isReturnDefaultValues를 켜지 않고 이 심볼만 잠재운다(다른 android API는 계속 시끄럽게).
        mockkStatic(Log::class)
        every { Log.w(any<String>(), any<String>(), any<Throwable>()) } returns 0
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
        unmockkStatic(Log::class)
    }

    private fun viewModel() = SettingsViewModel(
        submitFeedback = submitFeedback,
        deleteAccount = deleteAccount,
        sessionPreferences = sessionPreferences,
        userPreferences = userPreferences,
        settingsPreferences = settingsPreferences,
    )

    @Test
    fun `저장된 거부가 화면에 반영된다`() = runTest {
        stored.value = false

        assertThat(viewModel().uiState.value.sessionRecordingEnabled).isFalse()
    }

    @Test
    fun `기본값은 켜짐이다`() = runTest {
        assertThat(viewModel().uiState.value.sessionRecordingEnabled).isTrue()
    }

    @Test
    fun `토글은 저장만 하고 상태는 저장된 값의 방출로 돌아온다`() = runTest {
        val vm = viewModel()

        vm.handleIntent(SettingsContract.Intent.SetSessionRecording(enabled = false))

        coVerify(exactly = 1) { settingsPreferences.setSessionRecordingEnabled(false) }
        // 스토어가 아직 새 값을 방출하지 않았으므로 스위치는 켜진 채다(낙관적 반전 없음).
        assertThat(vm.uiState.value.sessionRecordingEnabled).isTrue()

        stored.value = false
        assertThat(vm.uiState.value.sessionRecordingEnabled).isFalse()
    }

    @Test
    fun `기록 설정 쓰기가 실패해도 크래시하지 않는다`() = runTest {
        coEvery { settingsPreferences.setSessionRecordingEnabled(any()) } throws IOException("prefs corrupt")
        val vm = viewModel()

        assertNothingEscapes {
            vm.handleIntent(SettingsContract.Intent.SetSessionRecording(enabled = false))
        }

        // 실패는 스위치가 저장된 값 그대로 머무는 것으로 드러난다.
        assertThat(vm.uiState.value.sessionRecordingEnabled).isTrue()
    }

    @Test
    fun `로그아웃은 세션을 먼저 비우고 이름을 비운다`() = runTest {
        viewModel().handleIntent(SettingsContract.Intent.Logout)

        // 역순이면 "인증됨 ∧ 이름 없음" 창이 생겨 게이트가 온보딩 화면을 스쳐 지나간다.
        coVerifyOrder {
            sessionPreferences.clear()
            userPreferences.clear()
        }
    }

    @Test
    fun `세션 clear가 실패해도 이름은 비워지고 크래시하지 않는다`() = runTest {
        coEvery { sessionPreferences.clear() } throws IOException("prefs corrupt")

        viewModel().handleIntent(SettingsContract.Intent.Logout)

        coVerify(exactly = 1) { userPreferences.clear() }
    }

    @Test
    fun `로그아웃 실패는 밖으로 던져지지 않는다`() = runTest {
        // prefs 쓰기는 손상·IO로 던진다. 잡지 않으면 사용자는 로그인된 채로 앱이 죽는다.
        coEvery { sessionPreferences.clear() } throws IOException("prefs corrupt")
        coEvery { userPreferences.clear() } throws IOException("prefs corrupt")

        assertNothingEscapes {
            viewModel().handleIntent(SettingsContract.Intent.Logout)
        }
    }

    @Test
    fun `세션 clear가 이 화면을 걷어내도 이름 정리는 끝난다`() = runTest {
        val vm = viewModel()
        var userCleared = false
        // 실제 순서: 세션 clear → 게이트가 로그인 화면으로 → 이 엔트리와 스코프가 사라진다.
        coEvery { sessionPreferences.clear() } coAnswers { vm.viewModelScope.cancel() }
        coEvery { userPreferences.clear() } coAnswers {
            currentCoroutineContext().ensureActive()
            userCleared = true
        }

        vm.handleIntent(SettingsContract.Intent.Logout)

        assertThat(userCleared).isTrue()
    }

    @Test
    fun `계정 삭제 중에는 뒤로가기가 수용되지 않는다`() = runTest {
        coEvery { deleteAccount() } coAnswers { awaitCancellation() }
        val vm = viewModel()
        val effects = collectSideEffects(vm)

        vm.handleIntent(SettingsContract.Intent.DeleteAccount)
        vm.handleIntent(SettingsContract.Intent.Back)

        assertThat(vm.uiState.value.isDeletingAccount).isTrue()
        assertThat(effects).isEmpty()
    }

    @Test
    fun `삭제 중이 아니면 뒤로가기가 전달된다`() = runTest {
        val vm = viewModel()
        val effects = collectSideEffects(vm)

        vm.handleIntent(SettingsContract.Intent.Back)

        assertThat(effects).containsExactly(SettingsContract.SideEffect.NavigateBack)
    }

    /**
     * `viewModelScope`엔 [kotlinx.coroutines.CoroutineExceptionHandler]가 없다 — 잡지 않은 예외는
     * 이 스레드의 uncaught 핸들러(앱에서는 메인 핸들러 = 크래시)로 올라간다.
     */
    private fun assertNothingEscapes(block: () -> Unit) {
        val uncaught = mutableListOf<Throwable>()
        val previous = Thread.currentThread().uncaughtExceptionHandler
        Thread.currentThread().uncaughtExceptionHandler = Thread.UncaughtExceptionHandler { _, e -> uncaught += e }
        try {
            block()
        } finally {
            Thread.currentThread().uncaughtExceptionHandler = previous
        }
        assertThat(uncaught).isEmpty()
    }

    private fun TestScope.collectSideEffects(vm: SettingsViewModel): List<SettingsContract.SideEffect> {
        val effects = mutableListOf<SettingsContract.SideEffect>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            vm.sideEffect.collect { effects += it }
        }
        return effects
    }
}
