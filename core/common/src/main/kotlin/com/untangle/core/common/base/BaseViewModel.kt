package com.untangle.core.common.base

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * 경량 MVI base. DPlay-Android의 BaseViewModel을 이식하고 AndroidArchi의 reducer(단일 변이 지점)를
 * 도입했다 — 외부 MVI 라이브러리(Orbit 등) 없이 자체 소유.
 *
 * 상태 변이는 오직 [reduce] → [dispatch] 한 경로로만 일어난다. collector·코루틴 콜백 등
 * ViewModel 곳곳에서 `uiState`를 직접 `update` 하지 않는다 — 모든 전이는 [reduce]에 선언하고
 * 그 전이를 유발하는 사실([BaseContract.ReducerEvent])을 [dispatch]로 흘려보낸다. 이렇게 하면
 * "상태가 어떻게 바뀌는가"가 [reduce] 한 곳에 모여 순수 함수로 검증 가능해진다.
 *
 * 피처 ViewModel은 이 클래스를 상속하고 `@HiltViewModel`을 직접 단다 (base는 @Inject 없음):
 *
 * ```
 * @HiltViewModel
 * class TodoViewModel @Inject constructor(...) :
 *     BaseViewModel<TodoContract.State, TodoContract.Intent, TodoContract.Event, TodoContract.SideEffect>(
 *         TodoContract.State(),
 *     ) {
 *     override fun handleIntent(intent: TodoContract.Intent) = when (intent) {
 *         // 상태만 바꾸는 인텐트 → 사실 이벤트로 변환해 dispatch
 *         is TodoContract.Intent.LongPress -> dispatch(TodoContract.Event.OptionsOpened(intent.todo))
 *         // 부수효과 인텐트 → setSideEffect / 코루틴
 *         ...
 *     }
 *     override fun reduce(state: TodoContract.State, event: TodoContract.Event): TodoContract.State =
 *         when (event) { is TodoContract.Event.OptionsOpened -> state.copy(optionsTarget = event.todo); ... }
 * }
 * ```
 *
 * 구독은 화면에서:
 * - [uiState]    → `collectAsStateWithLifecycle()`
 * - [sideEffect] → `LaunchedEffect` 안에서 collect (일회성)
 *
 * @param STATE 화면 상태 타입
 * @param INTENT 인텐트 타입
 * @param EVENT 리듀서 이벤트 타입(상태 전이를 유발하는 사실 — [reduce]의 입력)
 * @param SIDE_EFFECT 일회성 효과 타입
 * @param initialState 초기 상태 (보통 빈 기본값 data class)
 */
abstract class BaseViewModel<STATE : BaseContract.State, INTENT : BaseContract.Intent, EVENT : BaseContract.ReducerEvent, SIDE_EFFECT : BaseContract.SideEffect>(
    initialState: STATE,
) : ViewModel() {

    private val _uiState = MutableStateFlow(initialState)

    /** 화면이 구독하는 상태 스트림. [collectAsStateWithLifecycle]로 구독한다. */
    val uiState: StateFlow<STATE> = _uiState.asStateFlow()

    /** 동기 읽기용 현재 상태 스냅샷. [handleIntent] 안에서 직전 상태를 참조할 때 사용한다. */
    protected val currentState: STATE
        get() = _uiState.value

    private val _sideEffect = Channel<SIDE_EFFECT>(Channel.BUFFERED)

    /**
     * 일회성 효과 스트림. `receiveAsFlow()`라 단일 수신자에게 정확히 한 번만 전달된다
     * (구성 변경 시 중복 수신/재방출 방지). 네비게이션·토스트·햅틱 등에 사용.
     */
    val sideEffect: Flow<SIDE_EFFECT> = _sideEffect.receiveAsFlow()

    /** 화면이 인텐트를 보내는 단일 진입점. 피처가 override하여 인텐트를 상태 이벤트(dispatch)·효과(setSideEffect)로 라우팅한다. */
    abstract fun handleIntent(intent: INTENT)

    /**
     * 상태 전이의 **유일한 선언 장소**. `(현재 상태, 사실 이벤트) → 다음 상태`의 순수 함수여야 한다.
     * 부수효과(코루틴 시작·채널 전송·로깅)를 절대 넣지 말 것 — 그런 것은 [handleIntent]가 담당하고,
     * 이 함수는 오직 새 [STATE] 인스턴스를 계산해 반환한다. 상태 전이를 여기 한 곳에 모으면
     * "무엇이 상태를 바꾸는가"가 exhaustive `when` 하나로 드러난다.
     */
    protected abstract fun reduce(state: STATE, event: EVENT): STATE

    /**
     * 상태 변이의 **유일한 경로**. [reduce]에 현재 상태와 [event]를 넘겨 계산된 다음 상태로 원자적 갱신한다.
     * ViewModel의 어떤 지점(인텐트 처리·Flow collect·코루틴 완료 등)에서든 상태를 바꾸려면 이 함수만 쓴다.
     */
    protected fun dispatch(event: EVENT) {
        _uiState.update { current -> reduce(current, event) }
    }

    /** 일회성 효과를 방출한다. viewModelScope에서 채널로 전송. */
    protected fun setSideEffect(effect: SIDE_EFFECT) {
        viewModelScope.launch { _sideEffect.send(effect) }
    }
}
