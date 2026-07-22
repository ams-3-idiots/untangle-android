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
 * 게이트가 그리는 화면 상태(#129/#131) — 인증([LoginState]) × 사용자 이름 × 온보딩 챗 완료
 * (모두 user prefs)의 파생 상태. `combine`이라 세 Flow가 모두 첫 방출을 마칠 때까지
 * [Loading](스플래시)이 유지된다 — 콜드 스타트에 prefs 로딩이 늦어 온보딩 화면이 깜빡
 * 나왔다 사라지는 플리커가 구조적으로 없다.
 */
internal sealed interface LoginGateUiState {
    data object Loading : LoginGateUiState
    data object Unauthenticated : LoginGateUiState

    /** 인증됐지만 이름 미설정 — 온보딩 이름 입력 화면. */
    data object Onboarding : LoginGateUiState

    /**
     * 앱 콘텐츠. [onboardingChatPending]=온보딩 챗 미완(#131, DataStore `onboardingChatDone`
     * 파생) → app이 온보딩 챗 시트를 강제 렌더(dismiss 불가). 완료 플래그가 true로 영속되면
     * 자연히 false로 흐른다.
     */
    data class App(val onboardingChatPending: Boolean) : LoginGateUiState
}

/**
 * Backs the [com.untangle.feature.login.LoginGate] — exposes the single gate signal
 * ([LoginGateUiState]). A plain [ViewModel] (not [com.untangle.core.common.base.BaseViewModel]):
 * the gate has no intents/effects of its own, it only combines the global session state with the
 * stored user name and the onboarding-chat-done flag, and swaps content.
 */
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
