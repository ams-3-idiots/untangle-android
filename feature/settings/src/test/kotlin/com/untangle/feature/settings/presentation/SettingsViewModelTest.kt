package com.untangle.feature.settings.presentation

import com.google.common.truth.Truth.assertThat
import com.untangle.core.navigation.PrivacyRoute
import com.untangle.feature.settings.domain.repository.AccountRepository
import com.untangle.feature.settings.domain.repository.ReportRepository
import io.mockk.Runs
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.just
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test

/**
 * Tier 3 — [SettingsViewModel]. 삭제 in-flight 중 뒤로가기는 `DELETE me` 왕복을 자르므로
 * 수용하지 않는다. 로그아웃의 로컬 clear 계약(순서·취소 내성·실패 격리)은
 * `AccountRepositoryImplTest`가 고정한다 — 여기선 위임만 확인한다.
 *
 * 화면 이용 기록 스위치는 개인정보 처리 화면 소유 — `PrivacyViewModelTest`가 고정한다.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SettingsViewModelTest {

    private val reportRepository: ReportRepository = mockk()
    private val accountRepository: AccountRepository = mockk()

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun viewModel() = SettingsViewModel(
        reportRepository = reportRepository,
        accountRepository = accountRepository,
    )

    @Test
    fun `개인정보 처리 행은 호스트에 이동을 요청한다`() = runTest {
        val vm = viewModel()
        val effects = collectSideEffects(vm)

        vm.handleIntent(SettingsContract.Intent.OpenPrivacy)

        assertThat(effects).containsExactly(SettingsContract.SideEffect.Navigate(PrivacyRoute))
    }

    @Test
    fun `로그아웃 인텐트는 repository에 위임한다`() = runTest {
        coEvery { accountRepository.logout() } just Runs

        viewModel().handleIntent(SettingsContract.Intent.Logout)

        coVerify(exactly = 1) { accountRepository.logout() }
    }

    @Test
    fun `계정 삭제 중에는 뒤로가기가 수용되지 않는다`() = runTest {
        coEvery { accountRepository.deleteAccount() } coAnswers { awaitCancellation() }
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

    private fun TestScope.collectSideEffects(vm: SettingsViewModel): List<SettingsContract.SideEffect> {
        val effects = mutableListOf<SettingsContract.SideEffect>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            vm.sideEffect.collect { effects += it }
        }
        return effects
    }
}
