package com.untangle.core.navigation

import androidx.navigation3.runtime.NavKey
import kotlinx.serialization.Serializable

@Serializable
data object TodoRoute : NavKey

@Serializable
data object ArchiveRoute : NavKey

/**
 * 백스택 목적지가 아니라 **오버레이 키** — app 라우터가 가로채 자기 ModalBottomSheet로 연다.
 * [itemId]는 쪼개기 컨텍스트 대상 id(없으면 일반 진입).
 */
@Serializable
data class ChatRoute(
    val itemId: String? = null,
) : NavKey

@Serializable
data object SettingsRoute : NavKey

@Serializable
data object PrivacyRoute : NavKey

@Serializable
data object NotificationSettingsRoute : NavKey
