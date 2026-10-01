package com.untangle.feature.login.presentation.login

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
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.core.ui.TrackScreenViewEvent
import com.untangle.core.ui.component.resolve

// 자체 SnackbarHostState — 게이트가 app Scaffold 위라 app 스낵바가 닿지 않는다.
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LoginRoute() {
    // 백스택 목적지가 아니라 app의 screen_view에 잡히지 않는다.
    TrackScreenViewEvent(screenName = "login")

    val viewModel: LoginViewModel = hiltViewModel()
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current

    LaunchedEffect(viewModel) {
        viewModel.sideEffect.collect { effect ->
            when (effect) {
                is LoginContract.SideEffect.ShowMessage ->
                    snackbarHostState.showSnackbar(effect.message.resolve(context))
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
            onNextClick = { viewModel.handleIntent(LoginContract.Intent.NextTapped) },
            onPageSettled = { viewModel.handleIntent(LoginContract.Intent.PageSettled(it)) },
            onGuestStartClick = { viewModel.handleIntent(LoginContract.Intent.StartAsGuest) },
            onDevStartClick = { viewModel.handleIntent(LoginContract.Intent.StartAsDev) },
            onTermsClick = { viewModel.handleIntent(LoginContract.Intent.TermsTapped) },
            onPrivacyClick = { viewModel.handleIntent(LoginContract.Intent.PrivacyTapped) },
            modifier = Modifier.padding(padding),
        )
    }
}
