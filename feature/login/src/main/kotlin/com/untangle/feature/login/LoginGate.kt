package com.untangle.feature.login

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.untangle.feature.login.domain.model.LoginState
import com.untangle.feature.login.presentation.LoginGateViewModel
import com.untangle.feature.login.presentation.SplashScreen
import com.untangle.feature.login.presentation.login.LoginRoute

/**
 * The public surface of feature:login — the **only** public symbol (everything else is `internal`,
 * per the vertical-slice rule). A mandatory login gate: the app wraps its whole UI with
 * `LoginGate { UntangleApp() }`, and [content] is composed **only** once a session exists.
 *
 * This is not a NavDisplay entry (it sits above the whole nav host, like feature:chat's
 * [com.untangle.feature.chat.ChatSheet] is not an entry) — it observes the global session state
 * and swaps between splash / login / app content. The forced-logout path (refresh reuse/failure →
 * session cleared) flows through this gate automatically: `loginState` flips to `Unauthenticated`
 * and the login screen returns.
 */
@Composable
fun LoginGate(content: @Composable () -> Unit) {
    val viewModel: LoginGateViewModel = hiltViewModel()
    val state by viewModel.loginState.collectAsStateWithLifecycle()

    when (state) {
        LoginState.Loading -> SplashScreen()
        LoginState.Unauthenticated -> LoginRoute()
        LoginState.Authenticated -> content()
    }
}
