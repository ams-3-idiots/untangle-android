package com.untangle.feature.auth.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.untangle.feature.auth.domain.model.AuthState
import com.untangle.feature.auth.domain.usecase.ObserveAuthStateUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

/**
 * Backs the [com.untangle.feature.auth.AuthGate] — exposes the single gate signal ([AuthState]).
 * A plain [ViewModel] (not [com.untangle.core.common.base.BaseViewModel]): the gate has no
 * intents/effects of its own, it only reflects the global session state and swaps content.
 */
@HiltViewModel
internal class AuthGateViewModel @Inject constructor(
    observeAuthState: ObserveAuthStateUseCase,
) : ViewModel() {

    val authState: StateFlow<AuthState> = observeAuthState()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = AuthState.Loading,
        )
}
