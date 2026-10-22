package com.untangle.feature.plan.presentation.component

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.BoundsTransform
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.SharedTransitionScope.ResizeMode.Companion.RemeasureToBounds
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection

private const val PLAN_VIEW_TRANSITION_MS = 500

internal fun <T> planViewTransitionSpec() = tween<T>(PLAN_VIEW_TRANSITION_MS)

// 전환 영역(SharedTransitionLayout)의 좌표다. 카드를 자를 스크롤 영역을 이 좌표로 옮긴다.
internal class PlanViewTransitionArea {
    var coordinates: LayoutCoordinates? = null
}

internal class PlanViewTransitionScope(
    val shared: SharedTransitionScope,
    val visibility: AnimatedVisibilityScope,
    val area: PlanViewTransitionArea,
)

// 보기 전환 영역 밖(미리보기·테스트)에서 그린 카드는 null이라 짝을 맞추지 않는다.
internal val LocalPlanViewTransition = staticCompositionLocalOf<PlanViewTransitionScope?> { null }

// 전환 중 카드는 오버레이에 그려져 스크롤의 클립을 벗어난다. 화면 밖에 배치된 카드가 다른 줄 위로 그려지지 않게
// 카드를 담은 스크롤 영역으로 다시 자른다. LazyColumn처럼 보이는 카드만 배치하는 곳에는 두지 않는다.
internal class PlanCardViewport(private val area: PlanViewTransitionArea?) : SharedTransitionScope.OverlayClip {
    private var coordinates: LayoutCoordinates? = null
    private val path = Path()

    val modifier: Modifier = Modifier.onPlaced { coordinates = it }

    override fun getClipPath(
        sharedContentState: SharedTransitionScope.SharedContentState,
        bounds: Rect,
        layoutDirection: LayoutDirection,
        density: Density,
    ): Path? {
        val root = area?.coordinates?.takeIf { it.isAttached } ?: return null
        val viewport = coordinates?.takeIf { it.isAttached } ?: return null
        path.reset()
        path.addRect(root.localBoundingBoxOf(viewport, clipBounds = false))
        return path
    }
}

// 스크롤 컨테이너의 modifier에 [PlanCardViewport.modifier]를 스크롤 바로 앞에 두고, 안쪽을 LocalPlanCardViewport로 감싼다.
@Composable
internal fun rememberPlanCardViewport(): PlanCardViewport {
    val area = LocalPlanViewTransition.current?.area
    return remember(area) { PlanCardViewport(area) }
}

internal val LocalPlanCardViewport = staticCompositionLocalOf<PlanCardViewport?> { null }

private data class PlanCardKey(val taskId: String)

// 두 보기에서 같은 할 일의 카드가 할 일 id로 짝을 맞춘다. 한 보기 안에서 같은 id의 카드는 하나여야 한다.
// 모든 카드가 같은 시간·곡선으로 움직이고, 짝 없는 카드와 한쪽에만 있는 내용은 같은 시간에 흐려지며 나타나고 사라진다.
@Composable
internal fun planCardBounds(taskId: String): Modifier {
    val scope = LocalPlanViewTransition.current ?: return Modifier
    val viewport = LocalPlanCardViewport.current
    return with(scope.shared) {
        val state = rememberSharedContentState(PlanCardKey(taskId))
        val enter = fadeIn(planViewTransitionSpec())
        val exit = fadeOut(planViewTransitionSpec())
        val boundsTransform = BoundsTransform { _, _ -> planViewTransitionSpec() }
        // 기본값(scaleToBounds)은 내용을 비율대로 늘려 글자까지 커진다. 카드를 매 프레임 옮겨 가는 크기로 다시 재어 바탕만 늘고 준다.
        val resize = RemeasureToBounds
        if (viewport == null) {
            Modifier.sharedBounds(state, scope.visibility, enter, exit, boundsTransform, resize)
        } else {
            Modifier.sharedBounds(state, scope.visibility, enter, exit, boundsTransform, resize, clipInOverlayDuringTransition = viewport)
        }
    }
}
