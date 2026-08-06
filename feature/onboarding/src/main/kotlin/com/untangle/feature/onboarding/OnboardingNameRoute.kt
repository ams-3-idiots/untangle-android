package com.untangle.feature.onboarding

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
 * feature:onboarding의 **유일한 public** 심볼. NavKey가 없다 — 백스택 목적지도 오버레이도 아니고
 * feature:login `LoginGate`의 `onboarding` **슬롯으로 app이 주입**한다(feature↛feature). 게이트가
 * app Scaffold **위**에서 렌더하므로 실패 스낵바는 자체 Scaffold 로컬 호스팅.
 * 정본: feature/onboarding/CLAUDE.md.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OnboardingNameRoute() {
    // 게이트 분기 화면 — 백스택 목적지가 아니라 app의 screen_view에 잡히지 않는다.
    TrackScreenViewEvent(screenName = "onboarding_name")

    val viewModel: OnboardingViewModel = hiltViewModel()
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current

    // 진입마다 제안을 다시 읽는다 — VM은 Activity 스코프로 잔존해 재온보딩 때 init이 재실행되지 않는다.
    LaunchedEffect(Unit) {
        viewModel.handleIntent(OnboardingContract.Intent.Entered)
    }

    LaunchedEffect(viewModel) {
        viewModel.sideEffect.collect { effect ->
            when (effect) {
                is OnboardingContract.SideEffect.ShowMessage ->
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
        OnboardingNameScreen(
            state = state,
            onNameChange = { viewModel.handleIntent(OnboardingContract.Intent.NameChanged(it)) },
            onConfirm = { viewModel.handleIntent(OnboardingContract.Intent.Confirm) },
            onSignOut = { viewModel.handleIntent(OnboardingContract.Intent.SignOut) },
            modifier = Modifier.padding(padding),
        )
    }
}
