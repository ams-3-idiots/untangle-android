package com.untangle.feature.onboarding.presentation

import com.google.common.truth.Truth.assertThat
import com.untangle.core.analytics.event.api.AnalyticsHelper
import com.untangle.core.datastore.user.UserPreferencesDataSource
import com.untangle.feature.onboarding.domain.usecase.SetUserNameUseCase
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test
import java.io.IOException

class OnboardingViewModelTest {

    private val prefs: UserPreferencesDataSource = mockk(relaxUnitFun = true)
    private val analytics: AnalyticsHelper = mockk(relaxed = true)

    private fun viewModel() = OnboardingViewModel(
        setUserName = SetUserNameUseCase(prefs),
        analytics = analytics,
    )

    /**
     * 효과는 `viewModelScope`가 채널로 **비동기 전송**하므로 단언 전에 스케줄러를 비워야 한다 —
     * 드레인 없이 읽으면 마지막 전송이 아직 수집되지 않아 실행 부하에 따라 결과가 갈린다.
     */
    private fun TestScope.collectSideEffects(vm: OnboardingViewModel): List<OnboardingContract.SideEffect> {
        val effects = mutableListOf<OnboardingContract.SideEffect>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            vm.sideEffect.collect { effects += it }
        }
        return effects
    }

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `저장에 성공하면 이름을 확정한다`() = runTest {
        val vm = viewModel()
        vm.handleIntent(OnboardingContract.Intent.NameChanged("김영희"))
        vm.handleIntent(OnboardingContract.Intent.Confirm)

        coVerify { prefs.setUserName("김영희") }
    }

    @Test
    fun `저장 성공 후에는 상태가 초기화된다`() = runTest {
        val vm = viewModel()
        vm.handleIntent(OnboardingContract.Intent.NameChanged("영희"))
        vm.handleIntent(OnboardingContract.Intent.Confirm)

        // VM이 Activity 스코프로 잔존하므로 재온보딩 진입 시 stale 이름·저장 상태가 남으면 안 된다.
        assertThat(vm.uiState.value).isEqualTo(OnboardingContract.State())
    }

    @Test
    fun `빈 이름으로는 저장하지 않는다`() = runTest {
        val vm = viewModel()
        vm.handleIntent(OnboardingContract.Intent.Confirm)

        coVerify(exactly = 0) { prefs.setUserName(any()) }
    }

    @Test
    fun `첫 저장 실패에는 탈출구가 열리지 않는다`() = runTest {
        coEvery { prefs.setUserName(any()) } throws IOException("store corrupt")

        val vm = viewModel()
        vm.handleIntent(OnboardingContract.Intent.NameChanged("영희"))
        vm.handleIntent(OnboardingContract.Intent.Confirm)

        assertThat(vm.uiState.value.canExit).isFalse()
    }

    @Test
    fun `저장이 연속으로 실패하면 탈출구가 열린다`() = runTest {
        coEvery { prefs.setUserName(any()) } throws IOException("store corrupt")

        val vm = viewModel()
        vm.handleIntent(OnboardingContract.Intent.NameChanged("영희"))
        vm.handleIntent(OnboardingContract.Intent.Confirm)
        vm.handleIntent(OnboardingContract.Intent.Confirm)

        // 영구적으로 실패하는 쓰기에서 이 화면의 유일한 출구(저장 성공)가 막히면 하드 락이 된다.
        assertThat(vm.uiState.value.canExit).isTrue()
    }

    @Test
    fun `탈출구를 쓰면 세션은 건드리지 않고 앱 종료 효과만 낸다`() = runTest {
        coEvery { prefs.setUserName(any()) } throws IOException("store corrupt")

        val vm = viewModel()
        val effects = collectSideEffects(vm)
        vm.handleIntent(OnboardingContract.Intent.NameChanged("영희"))
        vm.handleIntent(OnboardingContract.Intent.Confirm)
        vm.handleIntent(OnboardingContract.Intent.Confirm)
        vm.handleIntent(OnboardingContract.Intent.Exit)
        advanceUntilIdle()

        // VM엔 세션을 건드릴 수 있는 의존성 자체가 없다 — 이름도 저장된 적이 없어 잃을 것이 없다.
        assertThat(effects).contains(OnboardingContract.SideEffect.ExitApp)
        assertThat(vm.uiState.value).isEqualTo(OnboardingContract.State())
    }

    @Test
    fun `임계치 전에는 종료 인텐트가 수용되지 않는다`() = runTest {
        val vm = viewModel()
        val effects = collectSideEffects(vm)
        vm.handleIntent(OnboardingContract.Intent.NameChanged("영희"))
        vm.handleIntent(OnboardingContract.Intent.Exit)
        advanceUntilIdle()

        assertThat(effects).isEmpty()
    }
}
