package com.untangle.feature.settings.presentation

import com.google.common.truth.Truth.assertThat
import com.untangle.core.datastore.session.SessionPreferencesDataSource
import com.untangle.core.datastore.settings.SettingsPreferencesDataSource
import com.untangle.core.datastore.user.UserPreferencesDataSource
import com.untangle.feature.settings.domain.usecase.DeleteAccountUseCase
import com.untangle.feature.settings.domain.usecase.SubmitFeedbackUseCase
import io.mockk.Runs
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test

/**
 * Tier 3 — [SettingsViewModel]의 화면 이용 기록 스위치(#209). 고정하는 성질은 셋이다:
 * 저장된 값이 상태의 유일한 출처라는 것(구독으로 들어온다), 인텐트가 **쓰기만** 한다는 것,
 * 그리고 쓰기가 반영되기 전까지 스위치가 낙관적으로 움직이지 않는다는 것 — 낙관적으로 움직이면
 * 쓰기 실패 시 "꺼져 보이는데 실제로는 수집 중"이 된다.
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
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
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
}
