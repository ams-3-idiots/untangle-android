package com.untangle.feature.splash.presentation

import com.google.common.truth.Truth.assertThat
import com.untangle.core.auth.AuthState
import com.untangle.core.auth.TokenManager
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SplashViewModelTest {

    private val tokenManager: TokenManager = mockk()

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `초기 Loading에서는 effect가 없다`() = runTest {
        val authState = MutableStateFlow<AuthState>(AuthState.Loading)
        val viewModel = viewModel(authState)
        val effects = collectSideEffects(viewModel)

        runCurrent()

        assertThat(effects).isEmpty()
    }

    @Test
    fun `초기 Authenticated이면 SessionAvailable을 정확히 한 번 보낸다`() = runTest {
        val viewModel = viewModel(MutableStateFlow<AuthState>(AuthState.Authenticated))
        val effects = collectSideEffects(viewModel)

        runCurrent()

        assertThat(effects).containsExactly(SplashContract.SideEffect.SessionAvailable)
    }

    @Test
    fun `초기 Unauthenticated이면 SessionUnavailable을 정확히 한 번 보낸다`() = runTest {
        val viewModel = viewModel(MutableStateFlow<AuthState>(AuthState.Unauthenticated))
        val effects = collectSideEffects(viewModel)

        runCurrent()

        assertThat(effects).containsExactly(SplashContract.SideEffect.SessionUnavailable)
    }

    @Test
    fun `Loading 뒤 Authenticated이면 SessionAvailable을 정확히 한 번 보낸다`() = runTest {
        val authState = MutableStateFlow<AuthState>(AuthState.Loading)
        val viewModel = viewModel(authState)
        val effects = collectSideEffects(viewModel)

        authState.value = AuthState.Authenticated
        runCurrent()

        assertThat(effects).containsExactly(SplashContract.SideEffect.SessionAvailable)
    }

    @Test
    fun `Loading 뒤 Unauthenticated이면 SessionUnavailable을 정확히 한 번 보낸다`() = runTest {
        val authState = MutableStateFlow<AuthState>(AuthState.Loading)
        val viewModel = viewModel(authState)
        val effects = collectSideEffects(viewModel)

        authState.value = AuthState.Unauthenticated
        runCurrent()

        assertThat(effects).containsExactly(SplashContract.SideEffect.SessionUnavailable)
    }

    @Test
    fun `첫 판정 뒤 auth 상태가 여러 번 바뀌어도 effect를 추가하지 않는다`() = runTest {
        val authState = MutableStateFlow<AuthState>(AuthState.Loading)
        val viewModel = viewModel(authState)
        val effects = collectSideEffects(viewModel)

        authState.value = AuthState.Authenticated
        authState.value = AuthState.Unauthenticated
        authState.value = AuthState.Authenticated
        runCurrent()

        assertThat(effects).containsExactly(SplashContract.SideEffect.SessionAvailable)
    }

    @Test
    fun `같은 auth StateFlow로 새 ViewModel을 만들면 다시 판정한다`() = runTest {
        val authState = MutableStateFlow<AuthState>(AuthState.Authenticated)
        val firstEffects = collectSideEffects(viewModel(authState))
        val secondEffects = collectSideEffects(viewModel(authState))

        runCurrent()

        assertThat(firstEffects).containsExactly(SplashContract.SideEffect.SessionAvailable)
        assertThat(secondEffects).containsExactly(SplashContract.SideEffect.SessionAvailable)
    }

    private fun TestScope.viewModel(authState: MutableStateFlow<AuthState>): SplashViewModel {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        every { tokenManager.authState } returns authState
        return SplashViewModel(tokenManager)
    }

    private fun TestScope.collectSideEffects(
        viewModel: SplashViewModel,
    ): List<SplashContract.SideEffect> {
        val effects = mutableListOf<SplashContract.SideEffect>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.sideEffect.collect { effects += it }
        }
        return effects
    }
}
