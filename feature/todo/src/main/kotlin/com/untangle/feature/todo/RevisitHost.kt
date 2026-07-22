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
 * Revisit(하루 리셋 회고) 게이트 (#141) — feature:todo의 세 번째 public 진입점
 * (`TodoRoute`/`todoEntry`, `ArchiveRoute`/`archiveEntry`에 이어).
 *
 * **NavKey도 백스택 목적지도 아니다.** feature:login의 `LoginGate`와 같은 슬롯 게이트 형상으로,
 * 앱 콘텐츠 전체를 감싸고 조건이 맞을 때만 그 위를 전체화면으로 덮는다:
 * `RevisitHost(enabled, onNavigate) { covering -> UntangleApp(...) }`.
 *
 * ### 컴포지션 구조가 계약이다
 * [content]는 **항상 같은 한 자리에서** 컴포즈되고, 회고는 그 위에 덮인다. `when`의 서로 다른
 * 분기에서 [content]를 호출하면 Compose가 이를 다른 그룹으로 취급해 아래의 컴포지션이 통째로
 * 폐기·재생성되고, NavDisplay/Navigator의 백스택 상태가 유실된다. 덮는 방식은 회고가 닫힐 때
 * 홈이 새로 뜨지 않으므로 깜빡임도 없앤다. 대가는 회고를 보는 동안에도 홈이 아래에서 미리
 * 컴포즈된다는 것인데(첫 Room 방출·리스트 1회 측정), 상태 유실보다 훨씬 싼 비용이라 감수한다.
 *
 * ### 판정 중(Deciding)에도 덮는다
 * 표시 여부는 DB 조회라 한 프레임 안에 끝나지 않는다. 판정 전에 [content]가 그대로 보이면 홈이
 * 번쩍였다가 회고가 덮이므로, [RevisitContract.State.Phase.Deciding] 동안에는 화면 없이 **불투명한
 * 배경면만** 덮어둔다. M3 `Surface`는 자체 `pointerInput`을 달아 뒤로 터치가 새지 않는다.
 *
 * @param enabled 회고를 판정·표시해도 되는 상황인지. 온보딩 챗이 강제로 떠 있는 동안 등에는
 *   `false`여야 하며, 그때는 판정 자체가 돌지 않는다(회고가 조용히 소비되는 것을 막는다).
 * @param onNavigate CTA가 방출한 중립 [NavKey]를 앱 라우터로 올려보내는 콜백(피처는 백스택을
 *   소유하지 않는다).
 * @param content 앱 콘텐츠 슬롯 — app이 주입한다(feature ↛ feature 유지). 인자는 **회고가 지금 앱
 *   콘텐츠를 덮고 있는지**(판정 중 포함)로, 그 아래 화면이 스스로 뜨는 표면(예: 오늘 0개일 때의
 *   챗 자동 오픈 #148)을 잠시 눌러 두는 데 쓴다 — 회고 CTA도 챗을 열기 때문에 겹치면 서로의
 *   진입을 덮어쓴다. 인자만 늘렸을 뿐 **호출 자리는 여전히 한 곳**이다(위 "컴포지션 구조가 계약").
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

    Box(modifier = Modifier.fillMaxSize()) {
        content(covering)

        if (covering) {
            Surface(
                modifier = Modifier.fillMaxSize(),
                color = UntangleTheme.colors.background.gray,
            ) {
                // Deciding이면 배경면만 — 판정이 끝나야 회고를 그린다.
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
