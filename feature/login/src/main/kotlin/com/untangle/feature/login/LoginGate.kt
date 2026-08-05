package com.untangle.feature.login

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.untangle.core.ui.TrackScreenViewEvent
import com.untangle.feature.login.presentation.LoginGateUiState
import com.untangle.feature.login.presentation.LoginGateViewModel
import com.untangle.feature.login.presentation.SplashScreen
import com.untangle.feature.login.presentation.login.LoginRoute

/**
 * The **only** public symbol of feature:login — a mandatory login gate the app wraps its whole UI
 * with. Not a NavDisplay entry: it sits above the nav host, observing session × user name ×
 * onboarding-chat-done, and swaps splash / login / onboarding / app content (forced logout flows
 * through automatically — the cleared session flips back to login). 정본: feature/login/CLAUDE.md.
 *
 * [onboarding] is a **slot** — feature↛feature forbids importing feature:onboarding, so the gate
 * decides *when*, the app injects *what*. [content]'s `onboardingChatPending` is true while the
 * onboarding chat has never been opened (persisted flag — survives process death); the app must
 * force-render the non-dismissable onboarding chat sheet while true.
 */
@Composable
fun LoginGate(
    onboarding: @Composable () -> Unit,
    content: @Composable (onboardingChatPending: Boolean) -> Unit,
) {
    val viewModel: LoginGateViewModel = hiltViewModel()
    val state by viewModel.gateState.collectAsStateWithLifecycle()

    when (val gate = state) {
        LoginGateUiState.Loading -> {
            // 게이트 분기 화면 — 백스택 목적지가 아니라 app의 screen_view에 잡히지 않는다. 계측이
            // 화면이 아니라 이 호스트에 있어야 `SplashScreen`의 프리뷰가 컴포지션 provider를
            // 요구하지 않는다.
            TrackScreenViewEvent(screenName = "splash")
            SplashScreen()
        }
        LoginGateUiState.Unauthenticated -> LoginRoute()
        LoginGateUiState.Onboarding -> onboarding()
        is LoginGateUiState.App -> content(gate.onboardingChatPending)
    }
}
