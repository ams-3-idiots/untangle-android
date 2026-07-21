package com.untangle.feature.login.presentation.onboarding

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
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.untangle.core.designsystem.theme.UntangleTheme

/**
 * Stateful 온보딩 이름 입력 호스트(#129). 게이트가 렌더하는 화면이라
 * ([com.untangle.feature.login.presentation.login.LoginRoute]와 동일하게
 * app Scaffold **위**에 있음) 실패 스낵바는 자체 Scaffold에 로컬 호스팅한다. 전면 배경은
 * 로그인 화면과 같은 `containerColor` 토큰 처리(시스템 바 뒤까지 채움).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun OnboardingNameRoute() {
    val viewModel: OnboardingViewModel = hiltViewModel()
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(viewModel) {
        viewModel.sideEffect.collect { effect ->
            when (effect) {
                is OnboardingContract.SideEffect.ShowMessage ->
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
        OnboardingNameScreen(
            state = state,
            onNameChange = { viewModel.handleIntent(OnboardingContract.Intent.NameChanged(it)) },
            onConfirm = { viewModel.handleIntent(OnboardingContract.Intent.Confirm) },
            onBack = { viewModel.handleIntent(OnboardingContract.Intent.Back) },
            modifier = Modifier.padding(padding),
        )
    }
}
