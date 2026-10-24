package com.untangle.core.navigation.util

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.scene.Scene

/*
 * 세 전환을 한 파일에 모아 두는 것이 요지다: 목적지별 오버라이드(`entry(metadata = ...)`)를
 * 두면 같은 back이 화면마다 다르게 보인다.
 * 위치가 움직이는 전환은 새 화면의 첫 구성이 만든 긴 프레임에서 툭 튀어 보이므로 페이드만 쓴다.
 */

private const val SCREEN_TRANSITION_MILLIS = 150

fun pushTransition(): AnimatedContentTransitionScope<Scene<NavKey>>.() -> ContentTransform =
    { fadeTransition() }

fun popTransition(): AnimatedContentTransitionScope<Scene<NavKey>>.() -> ContentTransform =
    { fadeTransition() }

fun predictivePopTransition(): AnimatedContentTransitionScope<Scene<NavKey>>.(Int) -> ContentTransform =
    { fadeTransition() }

private fun fadeTransition(): ContentTransform =
    fadeIn(tween(SCREEN_TRANSITION_MILLIS)) togetherWith fadeOut(tween(SCREEN_TRANSITION_MILLIS))
