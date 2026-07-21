package com.untangle.feature.login.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.untangle.feature.login.domain.model.LoginState
import com.untangle.feature.login.domain.usecase.ObserveLoginStateUseCase
import com.untangle.feature.login.domain.usecase.ObserveUserNameUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

/**
 * 게이트가 그리는 화면 상태(#129) — 인증([LoginState]) × 사용자 이름(user prefs)의 파생 상태.
 * `combine`이라 두 Flow가 모두 첫 방출을 마칠 때까지 [Loading](스플래시)이 유지된다 — 콜드
 * 스타트에 이름 로딩이 늦어 온보딩 화면이 깜빡 나왔다 사라지는 플리커가 구조적으로 없다.
 */
internal sealed interface LoginGateUiState {
    data object Loading : LoginGateUiState
    data object Unauthenticated : LoginGateUiState

    /** 인증됐지만 이름 미설정 — 온보딩 이름 입력 화면. */
    data object Onboarding : LoginGateUiState

    /** 앱 콘텐츠. [justOnboarded]=이번 세션에 온보딩을 막 마침 → app이 챗 오버레이를 1회 자동 오픈. */
    data class App(val justOnboarded: Boolean) : LoginGateUiState
}

/**
 * Backs the [com.untangle.feature.login.LoginGate] — exposes the single gate signal
 * ([LoginGateUiState]). A plain [ViewModel] (not [com.untangle.core.common.base.BaseViewModel]):
 * the gate has no intents/effects of its own, it only combines the global session state with the
 * stored user name and swaps content.
 */
@HiltViewModel
internal class LoginGateViewModel @Inject constructor(
    observeAuthState: ObserveLoginStateUseCase,
    observeUserName: ObserveUserNameUseCase,
) : ViewModel() {

    /**
     * 이번 세션(ViewModel 생존 동안)에 온보딩 화면을 거쳤는가 — [LoginGateUiState.App.justOnboarded]의
     * 근거. 프로세스 데스 후 재생성 시엔 이름이 이미 저장돼 있어 false로 시작한다(자동 오픈 없음).
     */
    private var sawOnboarding = false

    val gateState: StateFlow<LoginGateUiState> = combine(
        observeAuthState(),
        observeUserName(),
    ) { auth, userName ->
        when (auth) {
            LoginState.Loading -> LoginGateUiState.Loading

            LoginState.Unauthenticated -> {
                sawOnboarding = false
                LoginGateUiState.Unauthenticated
            }

            LoginState.Authenticated ->
                if (userName == null) {
                    sawOnboarding = true
                    LoginGateUiState.Onboarding
                } else {
                    LoginGateUiState.App(justOnboarded = sawOnboarding)
                }
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = LoginGateUiState.Loading,
    )
}
