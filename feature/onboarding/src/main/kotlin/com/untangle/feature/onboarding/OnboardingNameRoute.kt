package com.untangle.feature.onboarding

import androidx.activity.compose.LocalActivity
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
import com.untangle.feature.onboarding.presentation.OnboardingContract
import com.untangle.feature.onboarding.presentation.OnboardingNameScreen
import com.untangle.feature.onboarding.presentation.OnboardingViewModel

/**
 * NavKey가 없다 — 백스택 목적지도 오버레이도 아니고 컴포지션 루트가 인증·이름 상태로 분기해
 * 직접 렌더한다. app Scaffold 밖이라 스낵바는 자체 Scaffold로 호스팅한다.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OnboardingNameRoute() {
    // 백스택 목적지가 아니라 app의 screen_view에 잡히지 않는다.
    TrackScreenViewEvent(screenName = "onboarding_name")

    val viewModel: OnboardingViewModel = hiltViewModel()
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current
    val activity = LocalActivity.current

    // 진입마다 제안을 다시 읽는다 — VM은 Activity 스코프로 잔존해 재온보딩 때 init이 재실행되지 않는다.
    LaunchedEffect(Unit) {
        viewModel.handleIntent(OnboardingContract.Intent.Entered)
    }

    LaunchedEffect(viewModel, activity) {
        viewModel.sideEffect.collect { effect ->
            when (effect) {
                is OnboardingContract.SideEffect.ShowMessage ->
                    snackbarHostState.showSnackbar(effect.message.resolve(context))

                // feature ↛ app이라 Activity 참조는 이 Route가 유일하게 가진다.
                OnboardingContract.SideEffect.ExitApp -> activity?.finish()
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
            onExit = { viewModel.handleIntent(OnboardingContract.Intent.Exit) },
            modifier = Modifier.padding(padding),
        )
    }
}
