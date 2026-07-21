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
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.feature.onboarding.presentation.OnboardingContract
import com.untangle.feature.onboarding.presentation.OnboardingNameScreen
import com.untangle.feature.onboarding.presentation.OnboardingViewModel

/**
 * The public surface of feature:onboarding — the **only** public symbol (everything else is
 * `internal`, per the vertical-slice rule). Stateful 온보딩 이름 입력 호스트(#129).
 *
 * NavKey가 없다: 백스택 목적지도 오버레이도 아니고, feature:login `LoginGate`의 `onboarding`
 * **슬롯으로 app이 주입**해 게이트가 Onboarding 상태일 때 렌더한다(feature↛feature — login은
 * 이 모듈을 모른다). 게이트가 렌더하는 화면이라(feature:login의 LoginRoute와 동일하게 app
 * Scaffold **위**에 있음) 실패 스낵바는 자체 Scaffold에 로컬 호스팅한다. 전면 배경은 로그인
 * 화면과 같은 `containerColor` 토큰 처리(시스템 바 뒤까지 채움).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OnboardingNameRoute() {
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
