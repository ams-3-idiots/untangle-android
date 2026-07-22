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
 * The public surface of feature:login — the **only** public symbol (everything else is `internal`,
 * per the vertical-slice rule). A mandatory login gate: the app wraps its whole UI with
 * `LoginGate(onboarding = { ... }) { onboardingChatPending -> UntangleApp(...) }`, and [content]
 * is composed **only** once a session exists AND the onboarding name step is done (#129).
 *
 * This is not a NavDisplay entry (it sits above the whole nav host, like feature:chat's
 * [com.untangle.feature.chat.ChatSheet] is not an entry) — it observes the combined gate state
 * (session × stored user name × onboarding-chat-done flag) and swaps between splash / login /
 * onboarding / app content. The forced-logout path (refresh reuse/failure → session cleared)
 * flows through this gate automatically: the state flips to `Unauthenticated` and the login
 * screen returns.
 *
 * [onboarding] is a **slot**: the onboarding name screen is owned by feature:onboarding, and
 * features never import each other (feature↛feature) — so the gate only decides *when* the
 * onboarding step shows, while the app injects *what* it renders (feature:onboarding's
 * `OnboardingNameRoute`). Onboarding completion still flows through shared state, not the slot:
 * the name lands in the user prefs store, whose Flow this gate combines.
 *
 * [content]'s `onboardingChatPending` is true while the onboarding chat is not yet completed
 * (#131, derived from the persisted `onboardingChatDone` DataStore flag) — the app must force-
 * render the onboarding chat sheet (non-dismissable) while it is true. Once feature:chat
 * persists the completion flag, the signal naturally flows to `false` — no in-memory session
 * bookkeeping, so the pending state survives process death and relaunches.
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
