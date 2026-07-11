package com.untangle.feature.auth

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.untangle.feature.auth.domain.model.AuthState
import com.untangle.feature.auth.presentation.AuthGateViewModel
import com.untangle.feature.auth.presentation.SplashScreen
import com.untangle.feature.auth.presentation.login.LoginRoute

/**
 * The public surface of feature:auth — the **only** public symbol (everything else is `internal`,
 * per the vertical-slice rule). A mandatory login gate: the app wraps its whole UI with
 * `AuthGate { UntangleApp() }`, and [content] is composed **only** once a session exists.
 *
 * This is not a NavDisplay entry (it sits above the whole nav host, like feature:chat's
 * [com.untangle.feature.chat.ChatSheet] is not an entry) — it observes the global session state
 * and swaps between splash / login / app content. The forced-logout path (refresh reuse/failure →
 * session cleared) flows through this gate automatically: `authState` flips to `Unauthenticated`
 * and the login screen returns.
 */
@Composable
fun AuthGate(content: @Composable () -> Unit) {
    val viewModel: AuthGateViewModel = hiltViewModel()
    val state by viewModel.authState.collectAsStateWithLifecycle()

    when (state) {
        AuthState.Loading -> SplashScreen()
        AuthState.Unauthenticated -> LoginRoute()
        AuthState.Authenticated -> content()
    }
}
