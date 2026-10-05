package com.untangle.core.navigation

import androidx.navigation3.runtime.NavKey
import kotlinx.serialization.Serializable

@Serializable
data object TodoRoute : NavKey

/** 계획 탭 목적지 — 하단 바에서 [TodoRoute] 위에 push된다. */
@Serializable
data object PlanRoute : NavKey

@Serializable
data object ArchiveRoute : NavKey

/**
 * 백스택 목적지가 아니라 **오버레이 키** — app 라우터가 가로채 자기 ModalBottomSheet로 연다.
 * [itemId]는 쪼개기 컨텍스트 대상 id(없으면 일반 진입).
 * [splitIntro]가 true면 쪼갤 대상 없이 설명용 할 일의 쪼개기 인사로 연다([itemId]와 함께 쓰지 않는다).
 * [source]는 계측 값일 뿐 챗 동작을 정하지 않는다(진입 방식은 [itemId]·[splitIntro]가 정한다).
 */
@Serializable
data class ChatRoute(
    val itemId: String? = null,
    val source: String = "unknown",
    val splitIntro: Boolean = false,
) : NavKey

@Serializable
data object SettingsRoute : NavKey

@Serializable
data object PrivacyRoute : NavKey

@Serializable
data object NotificationSettingsRoute : NavKey

/** [taskId]는 시간을 잴 할 일의 `tasks.id` — 할 일 없이 여는 경로는 이번 범위에 없다. */
@Serializable
data class TimerRoute(
    val taskId: String,
) : NavKey
