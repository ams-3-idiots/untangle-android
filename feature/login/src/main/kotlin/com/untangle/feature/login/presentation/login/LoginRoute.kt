package com.untangle.feature.login.presentation.login

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.feature.login.R
import kotlinx.coroutines.launch

/**
 * Stateful host for the login screen. Owns the [LoginViewModel], drives the Credential Manager
 * flow, and hosts its **own** [SnackbarHostState] — the gate sits ABOVE the app-level Scaffold,
 * so failure messages are surfaced on a local Scaffold here. The full-screen background comes from
 * the Scaffold's `containerColor` (a token) so it fills behind the system bars too.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LoginRoute() {
    val viewModel: LoginViewModel = hiltViewModel()
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val clientId = stringResource(R.string.google_web_client_id)

    LaunchedEffect(viewModel) {
        viewModel.sideEffect.collect { effect ->
            when (effect) {
                is LoginContract.SideEffect.ShowMessage ->
                    snackbarHostState.showSnackbar(effect.message)
            }
        }
    }

    Scaffold(
        containerColor = UntangleTheme.colors.background.basic,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = {
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier.navigationBarsPadding(),
            )
        },
    ) { padding ->
        LoginScreen(
            state = state,
            onGoogleSignInClick = {
                scope.launch {
                    runCatching { requestGoogleIdToken(context.findActivity(), clientId) }
                        .onSuccess { viewModel.handleIntent(LoginContract.Intent.SubmitIdToken(it)) }
                        .onFailure { viewModel.handleIntent(LoginContract.Intent.SignInFailed(it.message)) }
                }
            },
            onDevSignInClick = { viewModel.handleIntent(LoginContract.Intent.DevSignIn) },
            modifier = Modifier.padding(padding),
        )
    }
}

/**
 * Walks the [Context] wrapper chain to the hosting [Activity] — Credential Manager needs an
 * Activity context to show its UI. `LocalContext` inside an Activity-hosted composition is an
 * Activity (or wraps one).
 */
internal tailrec fun Context.findActivity(): Activity = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> error("LoginRoute must be hosted in an Activity context.")
}
