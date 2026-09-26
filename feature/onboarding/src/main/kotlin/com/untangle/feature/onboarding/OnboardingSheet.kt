package com.untangle.feature.onboarding

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.core.ui.TrackScreenViewEvent
import com.untangle.core.ui.component.resolve
import com.untangle.feature.onboarding.presentation.OnboardingScreen
import com.untangle.feature.onboarding.presentation.OnboardingViewModel
import com.untangle.feature.onboarding.presentation.contract.OnboardingContract
import java.util.UUID

/**
 * 시트의 content만 그린다 — 시트 state·제스처 차단·재표시는 app이 소유한다. 스낵바는 여기서 호스팅한다:
 * 시트는 자체 window라 app window의 스낵바는 시트 뒤에 그려진다.
 *
 * @param onDismiss [홈으로 가기]에서만 발화한다.
 */
@Composable
fun OnboardingSheet(onDismiss: () -> Unit) {
    // 기본 owner(Activity)의 기본 키면 같은 Activity에서 게이트가 온보딩을 다시 띄울 때 끝난 대화가 재사용되고
    // init(시드·진입 계측·완료 플래그)이 돌지 않는다 — 표시마다 새 키, 구성 변경엔 같은 키.
    val viewModelKey = rememberSaveable { UUID.randomUUID().toString() }
    val viewModel: OnboardingViewModel = hiltViewModel(key = viewModelKey)
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current

    // NavDisplay entry가 아니라 app이 여는 시트라 백스택 기반 화면 조회 계측이 닿지 않는다.
    TrackScreenViewEvent(SCREEN_CHAT_ONBOARDING)

    LaunchedEffect(viewModel) {
        viewModel.sideEffect.collect { effect ->
            when (effect) {
                is OnboardingContract.SideEffect.ShowMessage ->
                    snackbarHostState.showSnackbar(effect.message.resolve(context))
                OnboardingContract.SideEffect.NavigateHome -> onDismiss()
            }
        }
    }

    Box {
        OnboardingScreen(state = state, onIntent = viewModel::handleIntent)
        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(horizontal = UntangleTheme.dimens.gutter)
                .padding(bottom = INPUT_STRIP_HEIGHT + 8.dp),
        )
    }
}

/** 입력 스트립 실측 높이(입력바 56 + 상하 패딩) — 스트립 패딩이 바뀌면 동반 수정. */
private val INPUT_STRIP_HEIGHT = 78.dp

private const val SCREEN_CHAT_ONBOARDING = "chat_onboarding"
