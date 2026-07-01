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
 * 경량 MVI base. DPlay-Android의 BaseViewModel을 이식했다 — 외부 MVI 라이브러리(Orbit 등) 없이 자체 소유.
 *
 * 피처 ViewModel은 이 클래스를 상속하고 `@HiltViewModel`을 직접 단다 (base는 @Inject 없음):
 *
 * ```
 * @HiltViewModel
 * class InboxViewModel @Inject constructor(...) :
 *     BaseViewModel<InboxState, InboxIntent, InboxSideEffect>(InboxState()) {
 *     override fun handleIntent(intent: InboxIntent) = when (intent) { ... }
 * }
 * ```
 *
 * 구독은 화면에서:
 * - [uiState]    → `collectAsStateWithLifecycle()`
 * - [sideEffect] → `LaunchedEffect` 안에서 collect (일회성)
 *
 * @param STATE 화면 상태 타입
 * @param INTENT 인텐트 타입
 * @param SIDE_EFFECT 일회성 효과 타입
 * @param initialState 초기 상태 (보통 빈 기본값 data class)
 */
abstract class BaseViewModel<STATE : BaseContract.State, INTENT : BaseContract.Intent, SIDE_EFFECT : BaseContract.SideEffect>(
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

    /** 화면이 인텐트를 보내는 단일 진입점. 피처가 override하여 인텐트별 상태 reduce / 효과 방출을 구현한다. */
    abstract fun handleIntent(intent: INTENT)

    /** 현재 상태를 기반으로 새 상태를 만들어 원자적으로 갱신한다. */
    protected fun updateState(reducer: STATE.() -> STATE) {
        _uiState.update { it.reducer() }
    }

    /** 일회성 효과를 방출한다. viewModelScope에서 채널로 전송. */
    protected fun setSideEffect(effect: SIDE_EFFECT) {
        viewModelScope.launch { _sideEffect.send(effect) }
    }
}
