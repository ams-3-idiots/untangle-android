package com.untangle.feature.login.presentation.login

import com.google.common.truth.Truth.assertThat
import com.untangle.core.analytics.crash.api.CrashReporter
import com.untangle.core.analytics.event.api.AnalyticsHelper
import com.untangle.feature.login.domain.model.LoginFailure
import com.untangle.feature.login.domain.model.LoginFailureReason
import com.untangle.feature.login.domain.repository.LoginRepository
import com.untangle.feature.login.domain.usecase.SeedSampleTasksUseCase
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.coVerifyOrder
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class LoginIntroViewModelTest {

    private val analytics: AnalyticsHelper = mockk(relaxed = true)
    private val seedSampleTasks: SeedSampleTasksUseCase = mockk(relaxed = true)
    private val crashReporter: CrashReporter = mockk(relaxed = true)
    private val loginRepository: LoginRepository = mockk {
        every { isDevSessionAvailable } returns false
    }
    private lateinit var viewModel: LoginViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        viewModel = LoginViewModel(loginRepository, analytics, seedSampleTasks, crashReporter)
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private val page get() = viewModel.uiState.value.page

    @Test
    fun `NextTapped는 0에서 2까지만 넘긴다`() {
        repeat(4) { viewModel.handleIntent(LoginContract.Intent.NextTapped) }

        assertThat(page).isEqualTo(2)
    }

    @Test
    fun `PageSettled는 page를 바꾸고 다른 장으로 옮겨 갈 때마다 계측한다`() {
        viewModel.handleIntent(LoginContract.Intent.PageSettled(1))
        viewModel.handleIntent(LoginContract.Intent.PageSettled(1))
        viewModel.handleIntent(LoginContract.Intent.PageSettled(0))
        viewModel.handleIntent(LoginContract.Intent.PageSettled(1))

        assertThat(page).isEqualTo(1)
        verify(exactly = 2) { analytics.logEvent("intro_page_viewed", mapOf("page" to "2")) }
        verify(exactly = 1) { analytics.logEvent("intro_page_viewed", mapOf("page" to "1")) }
    }

    @Test
    fun `NextTapped 자체는 계측하지 않는다`() {
        viewModel.handleIntent(LoginContract.Intent.NextTapped)

        verify(exactly = 0) { analytics.logEvent("intro_page_viewed", any()) }
    }

    @Test
    fun `발급 중에는 장이 넘어가지 않는다`() {
        coEvery { loginRepository.startGuestSession() } coAnswers { awaitCancellation() }
        viewModel.handleIntent(LoginContract.Intent.PageSettled(2))
        viewModel.handleIntent(LoginContract.Intent.StartAsGuest)
        assertThat(viewModel.uiState.value.isLoading).isTrue()

        viewModel.handleIntent(LoginContract.Intent.PageSettled(0))
        viewModel.handleIntent(LoginContract.Intent.NextTapped)

        assertThat(page).isEqualTo(2)
    }

    @Test
    fun `발급에 실패해도 3장에 남고 실패를 기록한다`() {
        coEvery { loginRepository.startGuestSession() } returns
            Result.failure(LoginFailure(LoginFailureReason.OFFLINE))
        viewModel.handleIntent(LoginContract.Intent.PageSettled(2))

        viewModel.handleIntent(LoginContract.Intent.StartAsGuest)

        assertThat(page).isEqualTo(2)
        assertThat(viewModel.uiState.value.isLoading).isFalse()
        verify { analytics.logEvent("login_failed", mapOf("reason" to LoginFailureReason.OFFLINE.wire)) }
    }

    @Test
    fun `게스트 시작은 설명용 할 일을 발급 전에 넣는다`() {
        coEvery { loginRepository.startGuestSession() } returns Result.success(Unit)

        viewModel.handleIntent(LoginContract.Intent.StartAsGuest)

        coVerifyOrder {
            seedSampleTasks()
            loginRepository.startGuestSession()
        }
    }

    @Test
    fun `시드가 실패해도 발급하고 실패를 보고한다`() {
        val boom = IllegalStateException("seed")
        coEvery { seedSampleTasks() } throws boom
        coEvery { loginRepository.startGuestSession() } returns Result.success(Unit)

        viewModel.handleIntent(LoginContract.Intent.StartAsGuest)

        coVerify(exactly = 1) { loginRepository.startGuestSession() }
        verify(exactly = 1) { crashReporter.recordException(boom) }
    }

    @Test
    fun `개발 계정 시작은 시드하지 않는다`() {
        coEvery { loginRepository.startDevSession() } returns Result.success(Unit)

        viewModel.handleIntent(LoginContract.Intent.StartAsDev)

        coVerify(exactly = 1) { loginRepository.startDevSession() }
        coVerify(exactly = 0) { seedSampleTasks() }
    }
}
