package com.untangle.feature.login.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.untangle.feature.login.domain.model.LoginState
import com.untangle.feature.login.domain.usecase.ObserveLoginStateUseCase
import com.untangle.feature.login.domain.usecase.ObserveOnboardingChatDoneUseCase
import com.untangle.feature.login.domain.usecase.ObserveUserNameUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

/**
 * `combine`이라 세 Flow가 모두 첫 방출을 마칠 때까지 [Loading](스플래시)이 유지된다 — 콜드스타트에
 * prefs 로딩이 늦어 온보딩 화면이 깜빡이는 플리커가 구조적으로 없다.
 */
internal sealed interface LoginGateUiState {
    data object Loading : LoginGateUiState
    data object Unauthenticated : LoginGateUiState

    data object Onboarding : LoginGateUiState

    data class App(val onboardingChatPending: Boolean) : LoginGateUiState
}

@HiltViewModel
internal class LoginGateViewModel @Inject constructor(
    observeAuthState: ObserveLoginStateUseCase,
    observeUserName: ObserveUserNameUseCase,
    observeOnboardingChatDone: ObserveOnboardingChatDoneUseCase,
) : ViewModel() {

    val gateState: StateFlow<LoginGateUiState> = combine(
        observeAuthState(),
        observeUserName(),
        observeOnboardingChatDone(),
    ) { auth, userName, onboardingChatDone ->
        when (auth) {
            LoginState.Loading -> LoginGateUiState.Loading

            LoginState.Unauthenticated -> LoginGateUiState.Unauthenticated

            LoginState.Authenticated ->
                if (userName == null) {
                    LoginGateUiState.Onboarding
                } else {
                    LoginGateUiState.App(onboardingChatPending = !onboardingChatDone)
                }
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = LoginGateUiState.Loading,
    )
}
