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

abstract class BaseViewModel<STATE : BaseContract.State, INTENT : BaseContract.Intent, EVENT : BaseContract.ReducerEvent, SIDE_EFFECT : BaseContract.SideEffect>(
    initialState: STATE,
) : ViewModel() {

    private val _uiState = MutableStateFlow(initialState)

    val uiState: StateFlow<STATE> = _uiState.asStateFlow()

    protected val currentState: STATE
        get() = _uiState.value

    private val _sideEffect = Channel<SIDE_EFFECT>(Channel.BUFFERED)

    val sideEffect: Flow<SIDE_EFFECT> = _sideEffect.receiveAsFlow()

    abstract fun handleIntent(intent: INTENT)

    protected abstract fun reduce(state: STATE, event: EVENT): STATE

    protected fun dispatch(event: EVENT) {
        _uiState.update { current -> reduce(current, event) }
    }

    protected fun setSideEffect(effect: SIDE_EFFECT) {
        viewModelScope.launch { _sideEffect.send(effect) }
    }
}
