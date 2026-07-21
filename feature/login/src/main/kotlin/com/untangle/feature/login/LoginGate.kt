package com.untangle.feature.login

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.untangle.feature.login.presentation.LoginGateUiState
import com.untangle.feature.login.presentation.LoginGateViewModel
import com.untangle.feature.login.presentation.SplashScreen
import com.untangle.feature.login.presentation.login.LoginRoute
import com.untangle.feature.login.presentation.onboarding.OnboardingNameRoute

/**
 * The public surface of feature:login — the **only** public symbol (everything else is `internal`,
 * per the vertical-slice rule). A mandatory login gate: the app wraps its whole UI with
 * `LoginGate { justOnboarded -> UntangleApp(...) }`, and [content] is composed **only** once a
 * session exists AND the onboarding name step is done (#129).
 *
 * This is not a NavDisplay entry (it sits above the whole nav host, like feature:chat's
 * [com.untangle.feature.chat.ChatSheet] is not an entry) — it observes the combined gate state
 * (session × stored user name) and swaps between splash / login / onboarding / app content. The
 * forced-logout path (refresh reuse/failure → session cleared) flows through this gate
 * automatically: the state flips to `Unauthenticated` and the login screen returns.
 *
 * [content]'s `justOnboarded` is true only when the user finished the name step **this session**
 * (in-memory, reset on process death) — the app uses it to auto-open the chat overlay exactly
 * once right after onboarding. Returning users (name already stored) always get `false`.
 */
@Composable
fun LoginGate(content: @Composable (justOnboarded: Boolean) -> Unit) {
    val viewModel: LoginGateViewModel = hiltViewModel()
    val state by viewModel.gateState.collectAsStateWithLifecycle()

    when (val gate = state) {
        LoginGateUiState.Loading -> SplashScreen()
        LoginGateUiState.Unauthenticated -> LoginRoute()
        LoginGateUiState.Onboarding -> OnboardingNameRoute()
        is LoginGateUiState.App -> content(gate.justOnboarded)
    }
}
