package com.untangle.feature.onboarding.presentation

import com.google.common.truth.Truth.assertThat
import com.untangle.core.analytics.event.api.AnalyticsHelper
import com.untangle.core.datastore.session.SessionPreferencesDataSource
import com.untangle.core.datastore.user.UserPreferencesDataSource
import com.untangle.feature.onboarding.domain.usecase.GetSuggestedNameUseCase
import com.untangle.feature.onboarding.domain.usecase.SetUserNameUseCase
import com.untangle.feature.onboarding.domain.usecase.SignOutUseCase
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test
import java.io.IOException

/**
 * [OnboardingViewModel]의 프리필 계약(#208)과 반복 실패 탈출구를 공개 표면(`handleIntent` →
 * `uiState`)으로만 고정한다. prefs datasource만 가짜이고 UseCase는 그 위의 실물(얇은 래퍼)이라,
 * 저장·소비·로그아웃 검증이 곧 datastore 호출 검증이 된다.
 */
class OnboardingViewModelTest {

    private val prefs: UserPreferencesDataSource = mockk(relaxUnitFun = true)
    private val sessionPrefs: SessionPreferencesDataSource = mockk(relaxUnitFun = true)
    private val analytics: AnalyticsHelper = mockk(relaxed = true)

    private fun viewModel() = OnboardingViewModel(
        setUserName = SetUserNameUseCase(prefs),
        getSuggestedName = GetSuggestedNameUseCase(prefs),
        signOut = SignOutUseCase(sessionPrefs),
        analytics = analytics,
    )

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `진입하면 provider가 남긴 제안이 프리필된다`() = runTest {
        every { prefs.suggestedName } returns flowOf("김영희")

        val vm = viewModel()
        vm.handleIntent(OnboardingContract.Intent.Entered)

        assertThat(vm.uiState.value.name).isEqualTo("김영희")
        // 프리필은 편집이 아니다 — 뒤늦게 오는 제안을 계속 받을 수 있어야 한다.
        assertThat(vm.uiState.value.hasEdited).isFalse()
    }

    @Test
    fun `제안이 없으면 빈 필드로 시작한다`() = runTest {
        every { prefs.suggestedName } returns flowOf(null)

        val vm = viewModel()
        vm.handleIntent(OnboardingContract.Intent.Entered)

        assertThat(vm.uiState.value.name).isEmpty()
    }

    @Test
    fun `편집을 시작한 뒤 도착한 제안은 입력을 덮지 않는다`() = runTest {
        val arrival = CompletableDeferred<Unit>()
        every { prefs.suggestedName } returns flow {
            arrival.await()
            emit("김영희")
        }

        val vm = viewModel()
        vm.handleIntent(OnboardingContract.Intent.Entered)
        vm.handleIntent(OnboardingContract.Intent.NameChanged("영"))
        arrival.complete(Unit)

        assertThat(vm.uiState.value.name).isEqualTo("영")
    }

    @Test
    fun `제안 읽기가 실패해도 온보딩은 진행된다`() = runTest {
        every { prefs.suggestedName } returns flow { throw IllegalStateException("store corrupt") }

        val vm = viewModel()
        vm.handleIntent(OnboardingContract.Intent.Entered)

        assertThat(vm.uiState.value.name).isEmpty()
    }

    @Test
    fun `저장에 성공하면 이름을 확정하고 제안을 소비한다`() = runTest {
        every { prefs.suggestedName } returns flowOf("김영희")

        val vm = viewModel()
        vm.handleIntent(OnboardingContract.Intent.Entered)
        vm.handleIntent(OnboardingContract.Intent.Confirm)

        coVerify { prefs.setUserName("김영희") }
        coVerify { prefs.setSuggestedName(null) }
    }

    @Test
    fun `저장 성공 후에는 상태가 초기화된다`() = runTest {
        every { prefs.suggestedName } returns flowOf("김영희")

        val vm = viewModel()
        vm.handleIntent(OnboardingContract.Intent.Entered)
        vm.handleIntent(OnboardingContract.Intent.NameChanged("영희"))
        vm.handleIntent(OnboardingContract.Intent.Confirm)

        // VM이 Activity 스코프로 잔존하므로 재온보딩 진입 시 stale 이름·편집 표시가 남으면 안 된다.
        assertThat(vm.uiState.value).isEqualTo(OnboardingContract.State())
    }

    @Test
    fun `재진입하면 제안을 다시 읽는다`() = runTest {
        every { prefs.suggestedName } returnsMany listOf(flowOf("김영희"), flowOf("박철수"))

        val vm = viewModel()
        vm.handleIntent(OnboardingContract.Intent.Entered)
        vm.handleIntent(OnboardingContract.Intent.Confirm)
        vm.handleIntent(OnboardingContract.Intent.Entered)

        assertThat(vm.uiState.value.name).isEqualTo("박철수")
    }

    @Test
    fun `빈 이름으로는 저장하지 않는다`() = runTest {
        every { prefs.suggestedName } returns flowOf(null)

        val vm = viewModel()
        vm.handleIntent(OnboardingContract.Intent.Entered)
        vm.handleIntent(OnboardingContract.Intent.Confirm)

        coVerify(exactly = 0) { prefs.setUserName(any()) }
    }

    @Test
    fun `제안 소비가 실패해도 이름 저장은 성공으로 처리된다`() = runTest {
        // 두 쓰기는 원자적이지 않다 — 이름은 저장돼 게이트가 넘어가는데 호출부만 실패로 알면
        // 리셋을 건너뛰어, 다른 계정으로 재로그인했을 때 이전 사용자 이름이 남는다.
        every { prefs.suggestedName } returns flowOf("김영희")
        coEvery { prefs.setSuggestedName(null) } throws IOException("prefs corrupt")

        val vm = viewModel()
        vm.handleIntent(OnboardingContract.Intent.Entered)
        vm.handleIntent(OnboardingContract.Intent.Confirm)

        coVerify(exactly = 1) { prefs.setUserName("김영희") }
        assertThat(vm.uiState.value).isEqualTo(OnboardingContract.State())
    }

    @Test
    fun `첫 저장 실패에는 탈출구가 열리지 않는다`() = runTest {
        every { prefs.suggestedName } returns flowOf(null)
        coEvery { prefs.setUserName(any()) } throws IOException("store corrupt")

        val vm = viewModel()
        vm.handleIntent(OnboardingContract.Intent.NameChanged("영희"))
        vm.handleIntent(OnboardingContract.Intent.Confirm)

        // 흔한 일시 실패 — 안내는 스낵바 재시도뿐이다.
        assertThat(vm.uiState.value.canSignOut).isFalse()
    }

    @Test
    fun `저장이 연속으로 실패하면 탈출구가 열린다`() = runTest {
        every { prefs.suggestedName } returns flowOf(null)
        coEvery { prefs.setUserName(any()) } throws IOException("store corrupt")

        val vm = viewModel()
        vm.handleIntent(OnboardingContract.Intent.NameChanged("영희"))
        vm.handleIntent(OnboardingContract.Intent.Confirm)
        vm.handleIntent(OnboardingContract.Intent.Confirm)

        // 영구적으로 실패하는 쓰기에서 이 화면의 유일한 출구(저장 성공)가 막히면 하드 락이 된다.
        assertThat(vm.uiState.value.canSignOut).isTrue()
    }

    @Test
    fun `탈출구로 로그아웃하면 세션이 비워지고 상태가 초기화된다`() = runTest {
        every { prefs.suggestedName } returns flowOf(null)
        coEvery { prefs.setUserName(any()) } throws IOException("store corrupt")

        val vm = viewModel()
        vm.handleIntent(OnboardingContract.Intent.NameChanged("영희"))
        vm.handleIntent(OnboardingContract.Intent.Confirm)
        vm.handleIntent(OnboardingContract.Intent.Confirm)
        vm.handleIntent(OnboardingContract.Intent.SignOut)

        // 세션만 비운다 — 이름은 애초에 저장된 적이 없다(userName == null이 이 화면의 진입 전제).
        coVerify(exactly = 1) { sessionPrefs.clear() }
        // 새 이탈 경로라 Cleared 규약을 따른다(VM은 Activity 스코프로 잔존).
        assertThat(vm.uiState.value).isEqualTo(OnboardingContract.State())
    }

    @Test
    fun `임계치 전에는 로그아웃 인텐트가 수용되지 않는다`() = runTest {
        every { prefs.suggestedName } returns flowOf(null)

        val vm = viewModel()
        vm.handleIntent(OnboardingContract.Intent.NameChanged("영희"))
        vm.handleIntent(OnboardingContract.Intent.SignOut)

        coVerify(exactly = 0) { sessionPrefs.clear() }
    }
}
