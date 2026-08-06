package com.untangle.core.common.base

import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class BaseViewModelTest {

    private data class CounterState(val count: Int = 0) : BaseContract.State

    private sealed interface CounterIntent : BaseContract.Intent {
        data object Increment : CounterIntent
        data object Buzz : CounterIntent
    }

    private sealed interface CounterEvent : BaseContract.ReducerEvent {
        data object Incremented : CounterEvent
    }

    private sealed interface CounterSideEffect : BaseContract.SideEffect {
        data object Buzzed : CounterSideEffect
    }

    private class CounterViewModel :
        BaseViewModel<CounterState, CounterIntent, CounterEvent, CounterSideEffect>(CounterState()) {

        override fun handleIntent(intent: CounterIntent) {
            when (intent) {
                CounterIntent.Increment -> dispatch(CounterEvent.Incremented)
                CounterIntent.Buzz -> setSideEffect(CounterSideEffect.Buzzed)
            }
        }

        public override fun reduce(state: CounterState, event: CounterEvent): CounterState =
            when (event) {
                CounterEvent.Incremented -> state.copy(count = state.count + 1)
            }

        fun triggerDispatch(event: CounterEvent) = dispatch(event)
        fun triggerSideEffect(effect: CounterSideEffect) = setSideEffect(effect)
        fun currentStateSnapshot(): CounterState = currentState
    }

    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun dispatch_appliesReduceResultToUiState() = runTest {
        val vm = CounterViewModel()
        assertThat(vm.uiState.value).isEqualTo(CounterState(0))

        vm.triggerDispatch(CounterEvent.Incremented)
        assertThat(vm.uiState.value).isEqualTo(CounterState(1))

        vm.triggerDispatch(CounterEvent.Incremented)
        assertThat(vm.uiState.value).isEqualTo(CounterState(2))
        assertThat(vm.currentStateSnapshot()).isEqualTo(CounterState(2))
    }

    @Test
    fun handleIntent_routesIncrementThroughDispatch() = runTest {
        val vm = CounterViewModel()

        vm.handleIntent(CounterIntent.Increment)

        assertThat(vm.uiState.value.count).isEqualTo(1)
    }

    @Test
    fun reduce_isReferentiallyTransparentAndSideEffectFree() = runTest {
        val vm = CounterViewModel()
        val input = CounterState(5)

        val first = vm.reduce(input, CounterEvent.Incremented)
        val second = vm.reduce(input, CounterEvent.Incremented)

        assertThat(first).isEqualTo(CounterState(6))
        assertThat(second).isEqualTo(first)
        assertThat(input).isEqualTo(CounterState(5))
        assertThat(vm.uiState.value).isEqualTo(CounterState(0))
    }

    @Test
    fun setSideEffect_emitsExactlyOnce() = runTest {
        val vm = CounterViewModel()

        vm.sideEffect.test {
            vm.triggerSideEffect(CounterSideEffect.Buzzed)

            assertThat(awaitItem()).isEqualTo(CounterSideEffect.Buzzed)
            expectNoEvents()
        }
    }

    @Test
    fun handleIntent_buzzEmitsSideEffectNotStateChange() = runTest {
        val vm = CounterViewModel()

        vm.sideEffect.test {
            vm.handleIntent(CounterIntent.Buzz)

            assertThat(awaitItem()).isEqualTo(CounterSideEffect.Buzzed)
            expectNoEvents()
        }
        assertThat(vm.uiState.value).isEqualTo(CounterState(0))
    }
}
