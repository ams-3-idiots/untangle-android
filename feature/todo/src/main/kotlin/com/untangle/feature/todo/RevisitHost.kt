package com.untangle.feature.todo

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
 * ### 컴포지션 구조가 계약이다
 * [content]는 **항상 같은 한 자리에서** 컴포즈되고 회고는 그 위에 덮인다. `when`의 서로 다른
 * 분기에서 [content]를 호출하면 Compose가 다른 그룹으로 취급해 아래 컴포지션이 폐기·재생성되고
 * NavDisplay/Navigator의 백스택 상태가 유실된다.
 *
 * ### 판정 중(Deciding)에도 덮는다
 * 표시 판정은 DB 조회라 한 프레임에 끝나지 않는다 — 판정 전에 [content]가 보이면 홈이 번쩍였다
 * 덮인다. M3 `Surface`는 자체 `pointerInput`이 있어 뒤로 터치가 새지 않는다.
 *
 * @param enabled `false`면 판정 자체가 돌지 않는다 — 온보딩 챗 강제 중 회고가 조용히 소비되는 것을 막는다.
 * @param content 인자는 **회고가 지금 덮고 있는지**(판정 중 포함) — 그 아래 화면이 스스로 뜨는
 *   표면(오늘 0개의 챗 자동 오픈)을 눌러 두는 데 쓴다. 겹치면 서로의 진입을 덮어쓴다.
 */
@Composable
fun RevisitHost(
    enabled: Boolean,
    onNavigate: (NavKey) -> Unit,
    content: @Composable (revisitCovering: Boolean) -> Unit,
) {
    val viewModel: RevisitViewModel = hiltViewModel()
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    // 중복 호출 가드는 ViewModel이 쥔다 — 구성 변경을 넘어 유지되어야 하기 때문.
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

    // 아래 오버레이 렌더 조건과 **같은 식**이어야 한다 — 두 곳이 갈라지면 덮여 있는데
    // 안 덮였다고 알리는 상태가 생긴다.
    val covering = enabled && state.phase != RevisitContract.State.Phase.Skip

    Box(modifier = Modifier.fillMaxSize()) {
        content(covering)

        if (covering) {
            Surface(
                modifier = Modifier.fillMaxSize(),
                color = UntangleTheme.colors.background.gray,
            ) {
                if (state.phase == RevisitContract.State.Phase.Show) {
                    RevisitScreen(
                        state = state,
                        onIntent = viewModel::handleIntent,
                    )
                }
            }
        }
    }
}
