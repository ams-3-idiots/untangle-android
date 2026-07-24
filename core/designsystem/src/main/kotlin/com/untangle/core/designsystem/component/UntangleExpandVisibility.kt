package com.untangle.core.designsystem.component

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/**
 * 세로 펼침/접힘 모션 프리미티브 — [AnimatedVisibility] + expandVertically(/shrinkVertically)
 * 래퍼로, fade 없이 높이 변화만 준다. core:common은 compose-free라 공유 자리는 designsystem.
 *
 * @param animateCollapse `true`(기본)면 펼침·접힘 양방향 슬라이드, `false`면 **펼칠 때만**
 *   애니메이션하고 접힘은 즉시 사라진다.
 */
@Composable
fun UntangleExpandVisibility(
    visible: Boolean,
    modifier: Modifier = Modifier,
    animateCollapse: Boolean = true,
    content: @Composable () -> Unit,
) {
    AnimatedVisibility(
        visible = visible,
        enter = expandVertically(animationSpec = tween(durationMillis = 200, easing = FastOutSlowInEasing)),
        exit = if (animateCollapse) {
            shrinkVertically(animationSpec = tween(durationMillis = 180, easing = FastOutSlowInEasing))
        } else {
            ExitTransition.None
        },
        modifier = modifier,
    ) {
        content()
    }
}
