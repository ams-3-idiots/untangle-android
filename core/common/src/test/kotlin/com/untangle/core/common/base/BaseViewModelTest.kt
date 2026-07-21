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

/**
 * [BaseViewModel] 계약 검증: (a) `dispatch` → `reduce` 결과가 uiState 에 반영되는 단일 변이 경로,
 * (b) `reduce` 순수성(referential transparency + 부수효과 없음), (c) `setSideEffect` → `sideEffect`
 * Flow 가 정확히 1회 방출(receiveAsFlow 단일 소비 계약).
 *
 * base 는 abstract 이고 `reduce`/`dispatch`/`setSideEffect`/`currentState` 는 protected 이므로
 * 테스트 전용 최소 서브클래스 [CounterViewModel] 로 노출한다:
 *  - `reduce` 는 override 시 protected→public 가시성 확대(오버라이드 시 허용)로 직접 호출 가능하게 함.
 *  - `dispatch`/`setSideEffect`/`currentState` 는 open 이 아니라 override 불가 → public 래퍼 메서드로 위임.
 *
 * `viewModelScope` 가 `Dispatchers.Main` 을 요구하므로 [Dispatchers.setMain] 으로 [StandardTestDispatcher]
 * 를 주입하고 `@After` 에서 [Dispatchers.resetMain] 한다.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class BaseViewModelTest {

    // ---- 테스트 전용 최소 MVI 계약 --------------------------------------------------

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

        // 순수 함수: 카운터 증가. override 로 protected→public 가시성 확대 → 테스트에서 직접 호출.
        public override fun reduce(state: CounterState, event: CounterEvent): CounterState =
            when (event) {
                CounterEvent.Incremented -> state.copy(count = state.count + 1)
            }

        // protected 멤버를 테스트에 노출하는 public 래퍼.
        fun triggerDispatch(event: CounterEvent) = dispatch(event)
        fun triggerSideEffect(effect: CounterSideEffect) = setSideEffect(effect)
        fun currentStateSnapshot(): CounterState = currentState
    }

    // ---- Main dispatcher 셋업 --------------------------------------------------------

    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    // ---- (a) dispatch → reduce 결과가 uiState 에 반영(단일 변이 경로) --------------------

    @Test
    fun dispatch_appliesReduceResultToUiState() = runTest {
        val vm = CounterViewModel()
        assertThat(vm.uiState.value).isEqualTo(CounterState(0))

        vm.triggerDispatch(CounterEvent.Incremented)
        assertThat(vm.uiState.value).isEqualTo(CounterState(1))

        vm.triggerDispatch(CounterEvent.Incremented)
        assertThat(vm.uiState.value).isEqualTo(CounterState(2))
        // currentState 스냅샷도 동일한 최신 값을 본다.
        assertThat(vm.currentStateSnapshot()).isEqualTo(CounterState(2))
    }

    @Test
    fun handleIntent_routesIncrementThroughDispatch() = runTest {
        val vm = CounterViewModel()

        vm.handleIntent(CounterIntent.Increment)

        assertThat(vm.uiState.value.count).isEqualTo(1)
    }

    // ---- (b) reduce 순수성 ------------------------------------------------------------

    @Test
    fun reduce_isReferentiallyTransparentAndSideEffectFree() = runTest {
        val vm = CounterViewModel()
        val input = CounterState(5)

        val first = vm.reduce(input, CounterEvent.Incremented)
        val second = vm.reduce(input, CounterEvent.Incremented)

        // 같은 입력 → 같은 출력.
        assertThat(first).isEqualTo(CounterState(6))
        assertThat(second).isEqualTo(first)
        // 입력 인스턴스를 변형하지 않는다(부수효과 없음).
        assertThat(input).isEqualTo(CounterState(5))
        // reduce 직접 호출은 uiState 를 건드리지 않는다(변이는 dispatch 만).
        assertThat(vm.uiState.value).isEqualTo(CounterState(0))
    }

    // ---- (c) setSideEffect → sideEffect Flow 정확히 1회 방출 -----------------------------

    @Test
    fun setSideEffect_emitsExactlyOnce() = runTest {
        val vm = CounterViewModel()

        vm.sideEffect.test {
            vm.triggerSideEffect(CounterSideEffect.Buzzed)

            assertThat(awaitItem()).isEqualTo(CounterSideEffect.Buzzed)
            // receiveAsFlow 단일 소비: 추가 방출 없음.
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
        // 효과 인텐트는 상태를 바꾸지 않는다.
        assertThat(vm.uiState.value).isEqualTo(CounterState(0))
    }
}
