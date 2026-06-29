package com.untangle.core.common.mvi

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
 * 경량 MVI base. 외부 MVI 라이브러리(Orbit 등) 없이 우리가 직접 소유한다.
 *
 * 피처 ViewModel은 이 클래스를 상속하고 `@HiltViewModel`을 직접 단다 (base는 @Inject 없음):
 *
 * ```
 * @HiltViewModel
 * class InboxViewModel @Inject constructor(...) :
 *     MviViewModel<InboxState, InboxIntent, InboxEffect>(InboxState()) {
 *     override fun handleIntent(intent: InboxIntent) = when (intent) { ... }
 * }
 * ```
 *
 * 구독은 화면에서:
 * - `state` → `collectAsStateWithLifecycle()`
 * - `effect` → `LaunchedEffect` 안에서 collect (일회성)
 *
 * @param S 화면 상태 타입
 * @param I 인텐트 타입
 * @param E 일회성 효과 타입
 * @param initialState 초기 상태 (보통 빈 기본값 data class)
 */
abstract class MviViewModel<S : UiState, I : UiIntent, E : UiEffect>(
    initialState: S,
) : ViewModel() {

    private val _state = MutableStateFlow(initialState)

    /** 화면이 구독하는 상태 스트림. [collectAsStateWithLifecycle]로 구독한다. */
    val state: StateFlow<S> = _state.asStateFlow()

    /**
     * 동기 읽기용 현재 상태 스냅샷. `handleIntent` 안에서 직전 상태를 참조할 때 사용한다.
     * (StateFlow.value 위임 — 항상 가장 최근에 reduce된 값을 돌려준다.)
     */
    val currentState: S
        get() = _state.value

    private val _effect = Channel<E>(Channel.BUFFERED)

    /**
     * 일회성 효과 스트림. `receiveAsFlow()`라 단일 수신자에게 정확히 한 번만 전달된다
     * (구성 변경 시 중복 수신/재방출 방지). 네비게이션·토스트·햅틱 등에 사용.
     */
    val effect: Flow<E> = _effect.receiveAsFlow()

    /**
     * 화면에서 인텐트를 보내는 단일 진입점. 단순히 [handleIntent]로 위임한다.
     * (추후 분석/로깅 훅을 한 곳에서 끼울 수 있도록 분리해 둔다.)
     */
    fun onIntent(intent: I) {
        handleIntent(intent)
    }

    /** 피처가 override하여 인텐트별 상태 reduce / 효과 방출을 구현한다. */
    protected abstract fun handleIntent(intent: I)

    /** 현재 상태를 기반으로 새 상태를 만들어 원자적으로 갱신한다. */
    protected fun setState(reduce: S.() -> S) {
        _state.update { it.reduce() }
    }

    /** 일회성 효과를 방출한다. viewModelScope에서 채널로 전송. */
    protected fun sendEffect(effect: E) {
        viewModelScope.launch { _effect.send(effect) }
    }
}
