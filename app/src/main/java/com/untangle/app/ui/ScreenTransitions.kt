package com.untangle.app.ui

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
 * 세 전환을 한 파일에 모아 두는 것이 요지다: 목적지별 오버라이드(`entry(metadata = ...)`)를
 * 두면 같은 back이 화면마다 다르게 보인다. 템포는 `UntangleTheme.motion` 토큰에서 오고
 * `ContentTransform` 조립만 여기 있다(core:designsystem은 Nav3를 모른다).
 */

private const val PARALLAX_DIVISOR = 4

internal fun pushTransition(
    motion: UntangleMotion,
): AnimatedContentTransitionScope<Scene<NavKey>>.() -> ContentTransform =
    { pushContentTransform(motion) }

internal fun popTransition(
    motion: UntangleMotion,
): AnimatedContentTransitionScope<Scene<NavKey>>.() -> ContentTransform =
    { popContentTransform(motion) }

/** 받은 스와이프 edge를 쓰지 않는 것이 요지 — 같은 pop인데 버튼과 제스처가 달라선 안 된다. */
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
