package com.untangle.feature.login

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.core.ui.TrackScreenViewEvent
import com.untangle.feature.login.presentation.LoginGateUiState
import com.untangle.feature.login.presentation.LoginGateViewModel
import com.untangle.feature.login.presentation.SplashScreen
import com.untangle.feature.login.presentation.login.LoginRoute

/**
 * NavDisplay 엔트리가 아니라 nav host **위**에 놓인다.
 *
 * [onboarding]이 슬롯인 이유 — feature↛feature라 feature:onboarding을 import할 수 없어서, 게이트는
 * *언제*만 정하고 *무엇*은 app이 주입한다. [content]의 `onboardingChatPending`이 true인 동안 app은
 * dismiss 불가 온보딩 챗 시트를 강제로 렌더해야 한다(영속 플래그 — 프로세스 데스 생존).
 */
@Composable
fun LoginGate(
    onboarding: @Composable () -> Unit,
    content: @Composable (onboardingChatPending: Boolean) -> Unit,
) {
    val viewModel: LoginGateViewModel = hiltViewModel()
    val state by viewModel.gateState.collectAsStateWithLifecycle()
    val motion = UntangleTheme.motion

    // 전이 축은 **단계**뿐이다 — 상태 전체를 targetState로 잡으면 App(pending=true)→App(false)가
    // 단계 전환으로 읽혀 [content]가 새 컴포지션에서 다시 만들어지고, 그 안의 NavDisplay 백스택과
    // Navigator 상태가 통째로 유실된다. pending은 아래 App 분기에서 **항상 같은 자리**로 읽어
    // 인자만 바뀌게 한다.
    AnimatedContent(
        targetState = state.stage,
        modifier = Modifier.fillMaxSize(),
        transitionSpec = {
            fadeIn(motion.spec()) togetherWith fadeOut(motion.spec()) using null
        },
        label = "login_gate",
    ) { stage ->
        when (stage) {
            GateStage.Loading -> {
                // 게이트 분기 화면 — 백스택 목적지가 아니라 app의 screen_view에 잡히지 않는다.
                // 계측이 화면이 아니라 이 호스트에 있어야 `SplashScreen`의 프리뷰가 컴포지션
                // provider를 요구하지 않는다.
                TrackScreenViewEvent(screenName = "splash")
                SplashScreen()
            }
            GateStage.Unauthenticated -> LoginRoute()
            GateStage.Onboarding -> onboarding()
            GateStage.App -> content(
                (state as? LoginGateUiState.App)?.onboardingChatPending ?: false,
            )
        }
    }
}

/**
 * 게이트가 화면을 바꾸는 축. `LoginGateUiState`를 그대로 쓰지 않는 이유는 `App`이 값을
 * 실어 나르기 때문 — 그 값이 바뀔 때마다 화면이 교체되면 앱 콘텐츠가 통째로 다시 만들어진다.
 */
private enum class GateStage { Loading, Unauthenticated, Onboarding, App }

private val LoginGateUiState.stage: GateStage
    get() = when (this) {
        LoginGateUiState.Loading -> GateStage.Loading
        LoginGateUiState.Unauthenticated -> GateStage.Unauthenticated
        LoginGateUiState.Onboarding -> GateStage.Onboarding
        is LoginGateUiState.App -> GateStage.App
    }
