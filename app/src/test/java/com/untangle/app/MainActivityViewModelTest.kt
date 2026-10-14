package com.untangle.app

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModelStore
import com.google.common.truth.Truth.assertThat
import com.untangle.core.auth.AuthState
import com.untangle.core.auth.TokenManager
import com.untangle.core.datastore.settings.SettingsPreferencesDataSource
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class MainActivityViewModelTest {
    private val authState = MutableStateFlow<AuthState>(AuthState.Loading)
    private val store = ViewModelStore()
    private lateinit var viewModel: MainActivityViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        val tokenManager = mockk<TokenManager>(relaxed = true)
        every { tokenManager.authState } returns authState
        every { tokenManager.userId } returns MutableStateFlow(null)
        val settingsPreferences = mockk<SettingsPreferencesDataSource>()
        every { settingsPreferences.notificationPermissionRequestCount } returns flowOf(0)
        viewModel = MainActivityViewModel(
            SavedStateHandle(), tokenManager, settingsPreferences,
            mockk(relaxed = true), mockk(relaxed = true), mockk(relaxed = true), mockk(relaxed = true),
        )
        store.put("root", viewModel)
    }

    @After
    fun tearDown() {
        store.clear()
        Dispatchers.resetMain()
    }

    @Test
    fun uiState_followsAuthStateAlone() = runTest {
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }

        assertThat(viewModel.uiState.value).isEqualTo(MainActivityUiState.Loading)

        authState.value = AuthState.Unauthenticated
        assertThat(viewModel.uiState.value).isEqualTo(MainActivityUiState.Login)

        authState.value = AuthState.Authenticated
        assertThat(viewModel.uiState.value).isEqualTo(MainActivityUiState.App)

        authState.value = AuthState.Unauthenticated
        assertThat(viewModel.uiState.value).isEqualTo(MainActivityUiState.Login)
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
