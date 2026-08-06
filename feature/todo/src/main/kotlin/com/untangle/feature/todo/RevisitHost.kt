package com.untangle.feature.todo

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.runtime.NavKey
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.feature.todo.presentation.revisit.RevisitContract
import com.untangle.feature.todo.presentation.revisit.RevisitScreen
import com.untangle.feature.todo.presentation.revisit.RevisitViewModel

/**
 * Revisit(하루 리셋 회고) 게이트 — NavKey도 백스택 목적지도 아닌 **슬롯 게이트**: 앱 콘텐츠 전체를
 * 감싸고 조건이 맞을 때만 그 위를 전체화면으로 덮는다.
 *
 * ### 컴포지션 구조가 계약이다
 * [content]는 **항상 같은 한 자리에서** 컴포즈되고, 회고는 그 위에 덮인다. `when`의 서로 다른
 * 분기에서 [content]를 호출하면 Compose가 이를 다른 그룹으로 취급해 아래의 컴포지션이 통째로
 * 폐기·재생성되고, NavDisplay/Navigator의 백스택 상태가 유실된다. 덮는 방식은 회고가 닫힐 때 홈이
 * 새로 뜨지 않아 깜빡임도 없다. 대가(회고 동안에도 홈이 아래에서 미리 컴포즈)는 상태 유실보다 싸다.
 *
 * ### 판정 중(Deciding)에도 덮는다
 * 표시 판정은 DB 조회라 한 프레임에 끝나지 않는다 — 판정 전에 [content]가 보이면 홈이 번쩍였다
 * 덮이므로, Deciding 동안 화면 없이 **불투명 배경면만** 덮는다. M3 `Surface`는 자체 `pointerInput`을
 * 달아 뒤로 터치가 새지 않는다.
 *
 * @param enabled 판정·표시 허용 신호 — `false`면 판정 자체가 돌지 않는다(온보딩 챗 강제 중 회고가
 *   조용히 소비되는 것을 막는다).
 * @param content 앱 콘텐츠 슬롯(app 주입 — feature ↛ feature 유지). 인자는 **회고가 지금 덮고
 *   있는지**(판정 중 포함): 그 아래 화면이 스스로 뜨는 표면(오늘 0개의 챗 자동 오픈)을 눌러 두는 데
 *   쓴다 — 회고 CTA도 챗을 열어 겹치면 서로의 진입을 덮어쓴다. 인자만 늘었을 뿐 **호출 자리는
 *   여전히 한 곳**이다(위 "컴포지션 구조가 계약").
 */
@Composable
fun RevisitHost(
    enabled: Boolean,
    onNavigate: (NavKey) -> Unit,
    content: @Composable (revisitCovering: Boolean) -> Unit,
) {
    val viewModel: RevisitViewModel = hiltViewModel()
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    // 판정은 허용된 순간에 한 번만 — 중복 호출 가드는 ViewModel이 쥔다(구성 변경을 넘어 유지).
    LaunchedEffect(enabled) {
        if (enabled) viewModel.resolve()
    }

    LaunchedEffect(viewModel) {
        viewModel.sideEffect.collect { effect ->
            when (effect) {
                is RevisitContract.SideEffect.Navigate -> onNavigate(effect.key)
            }
        }
    }

    // 회고가 지금 앱 콘텐츠를 덮고 있는가 — 판정 중(Deciding)도 "덮은" 상태다. 아래 오버레이
    // 렌더 조건과 **같은 식**을 쓴다(두 곳이 갈라지면 덮여 있는데 안 덮였다고 알리는 상태가
    // 생긴다). CTA로 닫으면 `Event.Closed`가 phase를 Skip으로 내려 곧바로 false가 된다.
    val covering = enabled && state.phase != RevisitContract.State.Phase.Skip

    val motion = UntangleTheme.motion

    Box(modifier = Modifier.fillMaxSize()) {
        content(covering)

        // 페이드는 **오버레이 쪽만** 감싼다 — [content]는 여전히 이 Box의 같은 한 자리에서 무조건
        // 컴포즈된다(위 "컴포지션 구조가 계약").
        AnimatedVisibility(
            visible = covering,
            enter = fadeIn(motion.spec()),
            exit = fadeOut(motion.spec()),
        ) {
            Surface(
                modifier = Modifier.fillMaxSize(),
                color = UntangleTheme.colors.background.gray,
            ) {
                // 판정 중이면 배경면만(스냅샷이 아직 없다). 조건이 `phase == Show`가 아닌 이유는
                // 퇴장 애니메이션 — 닫히는 순간 phase는 이미 Skip이라 회고가 먼저 사라진 빈 배경만
                // 페이드된다. 스냅샷은 닫힌 뒤에도 남으므로 그것으로 그린다.
                if (state.record != null) {
                    RevisitScreen(
                        state = state,
                        onIntent = viewModel::handleIntent,
                    )
                }
            }
        }
    }
}
