package com.untangle.app

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.scene.Scene
import com.untangle.core.designsystem.theme.UntangleMotion

/*
 * 백스택 화면 전환 — Material shared-axis X(수평 슬라이드 + 페이드). 템포는 전부
 * `UntangleTheme.motion`에서 오고, `ContentTransform` 조립만 여기 있다
 * (core:designsystem은 Nav3를 모른다 — 값은 토큰, 조립은 app).
 *
 * 세 전환을 한 파일에 모아 두는 것이 요지다: 목적지별 오버라이드(`entry(metadata = ...)`)를
 * 두면 같은 back이 화면마다 다르게 보인다.
 */

/**
 * 나가는 화면이 움직이는 비율. 들어오는 화면이 전폭을 이동하는 동안 1/4만 밀려, 두 화면이
 * 같은 축 위 다른 깊이에 있는 것처럼 읽힌다.
 */
private const val PARALLAX_DIVISOR = 4

/** push: 새 화면이 오른쪽에서 들어오고, 기존 화면은 왼쪽으로 패럴럭스만큼 밀린다. */
internal fun pushTransition(
    motion: UntangleMotion,
): AnimatedContentTransitionScope<Scene<NavKey>>.() -> ContentTransform =
    { pushContentTransform(motion) }

/** pop: [pushTransition]의 정확한 역방향. */
internal fun popTransition(
    motion: UntangleMotion,
): AnimatedContentTransitionScope<Scene<NavKey>>.() -> ContentTransform =
    { popContentTransform(motion) }

/**
 * predictive(스와이프) pop: [popTransition]과 **같은** 결과다. 스와이프 edge를 받지만 쓰지
 * 않는 것이 요지 — 같은 pop인데 버튼과 제스처가 다른 모양이어선 안 된다.
 */
internal fun predictivePopTransition(
    motion: UntangleMotion,
): AnimatedContentTransitionScope<Scene<NavKey>>.(Int) -> ContentTransform =
    { popContentTransform(motion) }

private fun pushContentTransform(motion: UntangleMotion): ContentTransform {
    val enter = slideInHorizontally(motion.spec()) { width -> width } +
        fadeIn(motion.spec())
    val exit = slideOutHorizontally(motion.spec()) { width -> -width / PARALLAX_DIVISOR } +
        fadeOut(motion.spec())
    return enter togetherWith exit
}

private fun popContentTransform(motion: UntangleMotion): ContentTransform {
    val enter = slideInHorizontally(motion.spec()) { width -> -width / PARALLAX_DIVISOR } +
        fadeIn(motion.spec())
    val exit = slideOutHorizontally(motion.spec()) { width -> width } +
        fadeOut(motion.spec())
    return enter togetherWith exit
}
