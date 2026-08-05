package com.untangle.feature.settings.presentation.privacy

import android.util.Log
import com.google.common.truth.Truth.assertThat
import com.untangle.core.datastore.settings.SettingsPreferencesDataSource
import io.mockk.Runs
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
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
 * Tier 3 — [PrivacyViewModel]. 고정하는 성질은 하나다: 화면 이용 기록 스위치의 유일한 출처가
 * **저장된 값**이라는 것 — 인텐트는 쓰기만 하고 상태는 구독으로 돌아오며, 쓰기가 반영되기
 * 전까지 낙관적으로 움직이지 않는다. 낙관적으로 움직이면 쓰기 실패 시 "꺼져 보이는데 실제로는
 * 수집 중"이 된다.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class PrivacyViewModelTest {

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

    private fun viewModel() = PrivacyViewModel(settingsPreferences = settingsPreferences)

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

        vm.handleIntent(PrivacyContract.Intent.SetSessionRecording(enabled = false))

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
            vm.handleIntent(PrivacyContract.Intent.SetSessionRecording(enabled = false))
        }

        // 실패는 스위치가 저장된 값 그대로 머무는 것으로 드러난다.
        assertThat(vm.uiState.value.sessionRecordingEnabled).isTrue()
    }

    @Test
    fun `뒤로가기는 호스트로 전달된다`() = runTest {
        val vm = viewModel()
        val effects = collectSideEffects(vm)

        vm.handleIntent(PrivacyContract.Intent.Back)

        assertThat(effects).containsExactly(PrivacyContract.SideEffect.NavigateBack)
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

    private fun TestScope.collectSideEffects(vm: PrivacyViewModel): List<PrivacyContract.SideEffect> {
        val effects = mutableListOf<PrivacyContract.SideEffect>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            vm.sideEffect.collect { effects += it }
        }
        return effects
    }
}
