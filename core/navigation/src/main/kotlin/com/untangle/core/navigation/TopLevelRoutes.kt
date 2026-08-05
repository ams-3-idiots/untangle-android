package com.untangle.core.navigation

import androidx.navigation3.runtime.NavKey
import kotlinx.serialization.Serializable

/** 단일 백스택의 시작 지점. */
@Serializable
data object TodoRoute : NavKey

@Serializable
data object ArchiveRoute : NavKey

/**
 * 모드 enum 자체는 feature:chat의 `internal` 소유물이라 여기 둘 수 없어, 이 모듈은 **진입
 * 지점**만 갖고 실제 모드 매핑은 feature:chat이 한다(`core:navigation`이 피처를 모른다는
 * 규칙을 깨지 않는 유일한 전달 방법).
 */
@Serializable
enum class ChatStartMode { BRAIN_DUMP }

/**
 * 유일한 **오버레이 키** — 백스택에 들어가지 않고 app 라우터가 가로채 ModalBottomSheet로 연다.
 * @param itemId 쪼개기 컨텍스트 대상 할 일 id(UUID); null = 새 대화.
 * @param startMode [itemId]와 배타적 — itemId가 있으면 컨텍스트 진입이 우선이고 무시된다.
 */
@Serializable
data class ChatRoute(
    val itemId: String? = null,
    val startMode: ChatStartMode? = null,
) : NavKey

@Serializable
data object SettingsRoute : NavKey
