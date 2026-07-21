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
 * `LoginGate(onboarding = { ... }) { justOnboarded -> UntangleApp(...) }`, and [content] is
 * composed **only** once a session exists AND the onboarding name step is done (#129).
 *
 * This is not a NavDisplay entry (it sits above the whole nav host, like feature:chat's
 * [com.untangle.feature.chat.ChatSheet] is not an entry) — it observes the combined gate state
 * (session × stored user name) and swaps between splash / login / onboarding / app content. The
 * forced-logout path (refresh reuse/failure → session cleared) flows through this gate
 * automatically: the state flips to `Unauthenticated` and the login screen returns.
 *
 * [onboarding] is a **slot**: the onboarding name screen is owned by feature:onboarding, and
 * features never import each other (feature↛feature) — so the gate only decides *when* the
 * onboarding step shows, while the app injects *what* it renders (feature:onboarding's
 * `OnboardingNameRoute`). Onboarding completion still flows through shared state, not the slot:
 * the name lands in the user prefs store, whose Flow this gate combines.
 *
 * [content]'s `justOnboarded` is true only when the user finished the name step **this session**
 * (in-memory, reset on process death) — the app uses it to auto-open the chat overlay exactly
 * once right after onboarding. Returning users (name already stored) always get `false`.
 */
@Composable
fun LoginGate(
    onboarding: @Composable () -> Unit,
    content: @Composable (justOnboarded: Boolean) -> Unit,
) {
    val viewModel: LoginGateViewModel = hiltViewModel()
    val state by viewModel.gateState.collectAsStateWithLifecycle()

    when (val gate = state) {
        LoginGateUiState.Loading -> SplashScreen()
        LoginGateUiState.Unauthenticated -> LoginRoute()
        LoginGateUiState.Onboarding -> onboarding()
        is LoginGateUiState.App -> content(gate.justOnboarded)
    }
}
