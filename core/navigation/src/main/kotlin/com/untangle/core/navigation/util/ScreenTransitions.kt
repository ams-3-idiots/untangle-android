package com.untangle.core.navigation.util

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.TweenSpec
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.scene.Scene

/*
 * 세 전환을 한 파일에 모아 두는 것이 요지다: 목적지별 오버라이드(`entry(metadata = ...)`)를
 * 두면 같은 back이 화면마다 다르게 보인다.
 */

private const val SCREEN_TRANSITION_MILLIS = 250
private const val PARALLAX_DIVISOR = 4

private fun <T> screenSpec(): TweenSpec<T> = tween(SCREEN_TRANSITION_MILLIS)

fun pushTransition(): AnimatedContentTransitionScope<Scene<NavKey>>.() -> ContentTransform =
    { pushContentTransform() }

fun popTransition(): AnimatedContentTransitionScope<Scene<NavKey>>.() -> ContentTransform =
    { popContentTransform() }

/** 받은 스와이프 edge를 쓰지 않는 것이 요지 — 같은 pop인데 버튼과 제스처가 달라선 안 된다. */
fun predictivePopTransition(): AnimatedContentTransitionScope<Scene<NavKey>>.(Int) -> ContentTransform =
    { popContentTransform() }

private fun pushContentTransform(): ContentTransform {
    val enter = slideInHorizontally(screenSpec()) { width -> width } +
        fadeIn(screenSpec())
    val exit = slideOutHorizontally(screenSpec()) { width -> -width / PARALLAX_DIVISOR } +
        fadeOut(screenSpec())
    return enter togetherWith exit
}

private fun popContentTransform(): ContentTransform {
    val enter = slideInHorizontally(screenSpec()) { width -> -width / PARALLAX_DIVISOR } +
        fadeIn(screenSpec())
    val exit = slideOutHorizontally(screenSpec()) { width -> width } +
        fadeOut(screenSpec())
    return enter togetherWith exit
}
