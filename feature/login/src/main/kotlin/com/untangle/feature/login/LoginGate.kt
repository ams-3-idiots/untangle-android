package com.untangle.feature.login

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.untangle.feature.login.presentation.LoginGateUiState
import com.untangle.feature.login.presentation.LoginGateViewModel
import com.untangle.feature.login.presentation.SplashScreen
import com.untangle.feature.login.presentation.login.LoginRoute

/**
 * NavDisplay 엔트리가 아니라 nav host **위**에 놓인다.
 *
 * [onboarding]이 슬롯인 이유 — feature↛feature라 feature:onboarding을 import할 수 없어서, 게이트는
 * *언제*만 정하고 *무엇*은 app이 주입한다. [content]의 `onboardingChatPending`이 true인 동안 app은
 * dismiss 불가 온보딩 챗 시트를 강제로 렌더해야 한다(영속 플래그 — 프로세스 데스 생존).
 */
@Composable
fun LoginGate(
    onboarding: @Composable () -> Unit,
    content: @Composable (onboardingChatPending: Boolean) -> Unit,
) {
    val viewModel: LoginGateViewModel = hiltViewModel()
    val state by viewModel.gateState.collectAsStateWithLifecycle()

    when (val gate = state) {
        LoginGateUiState.Loading -> SplashScreen()
        LoginGateUiState.Unauthenticated -> LoginRoute()
        LoginGateUiState.Onboarding -> onboarding()
        is LoginGateUiState.App -> content(gate.onboardingChatPending)
    }
}
