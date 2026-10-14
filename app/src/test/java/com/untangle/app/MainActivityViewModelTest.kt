package com.untangle.app

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModelStore
import com.google.common.truth.Truth.assertThat
import com.untangle.app.attribution.InstallAttribution
import com.untangle.core.auth.AuthState
import com.untangle.core.auth.TokenManager
import com.untangle.core.datastore.settings.SettingsPreferencesDataSource
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class MainActivityViewModelTest {
    private val store = ViewModelStore()
    private val tokenManager = mockk<TokenManager>(relaxed = true)
    private val authState = MutableStateFlow<AuthState>(AuthState.Loading)
    private val installAttribution = mockk<InstallAttribution>(relaxed = true)
    private lateinit var viewModel: MainActivityViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        every { tokenManager.authState } returns authState
        every { tokenManager.userId } returns MutableStateFlow(null)
        val settingsPreferences = mockk<SettingsPreferencesDataSource>()
        every { settingsPreferences.notificationPermissionRequestCount } returns flowOf(0)
        viewModel = MainActivityViewModel(
            SavedStateHandle(), tokenManager, settingsPreferences,
            mockk(relaxed = true), mockk(relaxed = true), mockk(relaxed = true), installAttribution,
        )
        store.put("root", viewModel)
    }

    @After
    fun tearDown() {
        store.clear()
        Dispatchers.resetMain()
    }

    @Test
    fun `초기화 작업과 세션 소실 신호 노출은 화면 상태를 만들지 않는다`() = runTest {
        verify(exactly = 1) { tokenManager.start() }
        assertThat(viewModel.authState).isSameInstanceAs(authState)
        coVerify(exactly = 1) { installAttribution.captureOnce() }
    }

    @Test
    fun consumePendingDeepLink_doesNotClearNewerLink() {
        viewModel.replacePendingDeepLink("untangle://plan")
        viewModel.replacePendingDeepLink("untangle://plan/add")

        viewModel.consumePendingDeepLink("untangle://plan")

        assertThat(viewModel.pendingDeepLink.value).isEqualTo("untangle://plan/add")

        viewModel.consumePendingDeepLink("untangle://plan/add")

        assertThat(viewModel.pendingDeepLink.value).isNull()
    }
}
