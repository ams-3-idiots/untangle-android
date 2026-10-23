package com.untangle.core.navigation.util

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.togetherWith
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.scene.Scene

/*
 * 세 전환을 한 파일에 모아 두는 것이 요지다: 목적지별 오버라이드(`entry(metadata = ...)`)를
 * 두면 같은 back이 화면마다 다르게 보인다.
 * 움직이는 전환은 새 화면의 첫 구성과 겹쳐 프레임이 끊기므로 화면은 바로 바뀐다.
 */

fun pushTransition(): AnimatedContentTransitionScope<Scene<NavKey>>.() -> ContentTransform =
    { noTransition() }

fun popTransition(): AnimatedContentTransitionScope<Scene<NavKey>>.() -> ContentTransform =
    { noTransition() }

fun predictivePopTransition(): AnimatedContentTransitionScope<Scene<NavKey>>.(Int) -> ContentTransform =
    { noTransition() }

private fun noTransition(): ContentTransform = EnterTransition.None togetherWith ExitTransition.None
