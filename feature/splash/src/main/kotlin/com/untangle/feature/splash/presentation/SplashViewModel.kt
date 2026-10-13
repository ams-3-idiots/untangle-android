package com.untangle.feature.splash.presentation

import androidx.lifecycle.viewModelScope
import com.untangle.core.auth.AuthState
import com.untangle.core.auth.TokenManager
import com.untangle.core.common.base.BaseViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
internal class SplashViewModel @Inject constructor(
    private val tokenManager: TokenManager,
) : BaseViewModel<
    SplashContract.State,
    SplashContract.Intent,
    SplashContract.Event,
    SplashContract.SideEffect,
    >(SplashContract.State) {

    init {
        viewModelScope.launch {
            when (tokenManager.authState.first { it != AuthState.Loading }) {
                AuthState.Authenticated -> setSideEffect(SplashContract.SideEffect.SessionAvailable)
                AuthState.Unauthenticated -> setSideEffect(SplashContract.SideEffect.SessionUnavailable)
                AuthState.Loading -> Unit
            }
        }
    }

    override fun handleIntent(intent: SplashContract.Intent) = Unit

    override fun reduce(
        state: SplashContract.State,
        event: SplashContract.Event,
    ): SplashContract.State = state
}
