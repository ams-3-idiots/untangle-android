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
 * 세로 펼침/접힘 모션 프리미티브 (#116 후속) — 섹션/리스트를 위→아래로 빠르게 펼치는 공유 애니메이션.
 * [AnimatedVisibility] + expandVertically(/shrinkVertically) 래퍼로, fade 없이 높이 변화만 준다
 * (fade 느낌 배제). 모든 UI 모듈이 의존하는 designsystem에 두는 공유 프리미티브 — 소비: feature 홈
 * 섹션·카드 하위작업 등. core:common은 compose-free라 여기 designsystem이 "공유" 자리(pressScaleClickable과 동일).
 *
 * @param visible 펼침(true)/접힘(false).
 * @param animateCollapse 접힘도 애니메이션할지. `true`(기본)면 펼침·접힘 양방향 슬라이드(섹션),
 *   `false`면 **펼칠 때만** 애니메이션하고 접힘은 즉시 사라진다(카드 하위작업 — 사용자 요청 #116 후속).
 * @param content 펼쳐질 내용(보통 카드들/하위작업 행의 Column).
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
