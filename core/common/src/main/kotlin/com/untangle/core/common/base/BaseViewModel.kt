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
 * 경량 MVI base. 상태 변이는 오직 [dispatch] → [reduce] 한 경로 — collector·코루틴 콜백에서
 * `uiState`를 직접 update 하지 않고, 전이를 유발한 사실([BaseContract.ReducerEvent])을
 * [dispatch]로 흘려보낸다. 정본: core/common/CLAUDE.md · 동작은 BaseViewModelTest가 고정.
 *
 * 피처 ViewModel은 이 클래스를 상속하고 `@HiltViewModel`을 직접 단다(base엔 @Inject 없음).
 * 구독은 화면에서 [uiState] → `collectAsStateWithLifecycle()` / [sideEffect] → `LaunchedEffect` collect.
 */
abstract class BaseViewModel<STATE : BaseContract.State, INTENT : BaseContract.Intent, EVENT : BaseContract.ReducerEvent, SIDE_EFFECT : BaseContract.SideEffect>(
    initialState: STATE,
) : ViewModel() {

    private val _uiState = MutableStateFlow(initialState)

    /** 화면이 구독하는 상태 스트림. */
    val uiState: StateFlow<STATE> = _uiState.asStateFlow()

    /** 동기 읽기용 현재 상태 스냅샷. [handleIntent] 안에서 직전 상태를 참조할 때 사용한다. */
    protected val currentState: STATE
        get() = _uiState.value

    private val _sideEffect = Channel<SIDE_EFFECT>(Channel.BUFFERED)

    /** 일회성 효과 스트림. `receiveAsFlow()`라 단일 수신자에게 정확히 한 번만 전달된다(구성 변경 시 재방출 없음). */
    val sideEffect: Flow<SIDE_EFFECT> = _sideEffect.receiveAsFlow()

    /** 화면이 인텐트를 보내는 단일 진입점. 피처가 override하여 인텐트를 상태 이벤트(dispatch)·효과(setSideEffect)로 라우팅한다. */
    abstract fun handleIntent(intent: INTENT)

    /**
     * 상태 전이의 **유일한 선언 장소** — `(현재 상태, 사실 이벤트) → 다음 상태`의 순수 함수.
     * 부수효과(코루틴 시작·채널 전송·로깅) 금지 — 그것은 [handleIntent] 몫이다.
     */
    protected abstract fun reduce(state: STATE, event: EVENT): STATE

    /** 상태 변이의 **유일한 경로**. [reduce]로 계산된 다음 상태로 원자적 갱신한다. */
    protected fun dispatch(event: EVENT) {
        _uiState.update { current -> reduce(current, event) }
    }

    /** 일회성 효과를 방출한다. viewModelScope에서 채널로 전송. */
    protected fun setSideEffect(effect: SIDE_EFFECT) {
        viewModelScope.launch { _sideEffect.send(effect) }
    }
}
