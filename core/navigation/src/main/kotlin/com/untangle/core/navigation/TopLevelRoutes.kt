package com.untangle.core.navigation

import androidx.navigation3.runtime.NavKey
import kotlinx.serialization.Serializable

@Serializable
data object TodoRoute : NavKey

@Serializable
data object ArchiveRoute : NavKey

/**
 * 모드 enum 자체는 feature:chat의 `internal` 소유물이라 여기 둘 수 없다 — 이 모듈에는 **진입
 * 지점**만 두고 매핑은 feature:chat이 한다(`core:navigation`이 피처를 모른다는 규칙을 깨지 않는
 * 유일한 전달 방법). 피처가 `when`으로 받으므로 상수를 늘리면 매핑 누락은 컴파일 에러가 된다.
 */
@Serializable
enum class ChatStartMode { BRAIN_DUMP }

/**
 * 백스택 목적지가 아니라 **오버레이 키** — app 라우터가 가로채 자기 ModalBottomSheet로 연다.
 * [itemId](쪼개기 컨텍스트 대상 id)와 [startMode]는 배타적이며, 있으면 [itemId]가 우선이다.
 */
@Serializable
data class ChatRoute(
    val itemId: String? = null,
    val startMode: ChatStartMode? = null,
) : NavKey

@Serializable
data object SettingsRoute : NavKey

@Serializable
data object PrivacyRoute : NavKey

@Serializable
data object NotificationSettingsRoute : NavKey
