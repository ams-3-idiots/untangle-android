package com.untangle.feature.login.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.untangle.feature.login.domain.model.LoginState
import com.untangle.feature.login.domain.usecase.ObserveLoginStateUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

/**
 * Backs the [com.untangle.feature.login.LoginGate] — exposes the single gate signal ([LoginState]).
 * A plain [ViewModel] (not [com.untangle.core.common.base.BaseViewModel]): the gate has no
 * intents/effects of its own, it only reflects the global session state and swaps content.
 */
@HiltViewModel
internal class LoginGateViewModel @Inject constructor(
    observeAuthState: ObserveLoginStateUseCase,
) : ViewModel() {

    val loginState: StateFlow<LoginState> = observeAuthState()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = LoginState.Loading,
        )
}
