package com.untangle.core.navigation

import androidx.navigation3.runtime.NavKey
import kotlinx.serialization.Serializable

/**
 * Top-level destination keys — the only navigation contract shared across features. Features
 * emit them via an `onNavigate: (NavKey) -> Unit` callback and never reference each other.
 * [TodoRoute] is the single back stack's start (one-tab); [ArchiveRoute]/[SettingsRoute]/
 * [PrivacyRoute] are ordinary back-stack destinations; [ChatRoute] alone is an **overlay key** —
 * the app's router intercepts it into a ModalBottomSheet and it is never added to the back stack.
 */
@Serializable
data object TodoRoute : NavKey

/**
 * 보관함 — the archived-tasks page. A back-stack destination reached from the home hamburger
 * menu; feature:todo owns the screen (`archiveEntry`), the app registers it in the NavDisplay.
 */
@Serializable
data object ArchiveRoute : NavKey

/**
 * 챗 오버레이를 **특정 모드로 바로 열기** 위한 중립 키. 모드 enum 자체는 feature:chat의
 * `internal` 소유물이라 여기 둘 수 없다 — 이 모듈에는 **진입 지점**만 두고 실제 모드 매핑은
 * feature:chat이 한다(`core:navigation`이 피처를 모른다는 규칙을 깨지 않는 유일한 전달 방법).
 * 진입점이 늘면 상수를 추가한다(피처가 `when`으로 받으므로 매핑 누락은 컴파일 에러).
 */
@Serializable
enum class ChatStartMode { BRAIN_DUMP }

/**
 * The chat overlay key. Not a back-stack destination — the app's router intercepts it and opens
 * an app-owned ModalBottomSheet whose content is feature:chat's `ChatSheet`.
 * @param itemId 쪼개기 컨텍스트로 열 때의 대상 할 일 id(UUID); null = 새 대화.
 * @param startMode 열자마자 진입할 플로우; **null = 기본 동작**. 두 인자는 서로 배타적 —
 *   [itemId]가 있으면 쪼개기 컨텍스트 진입이 우선이고 [startMode]는 무시된다.
 */
@Serializable
data class ChatRoute(
    val itemId: String? = null,
    val startMode: ChatStartMode? = null,
) : NavKey

/**
 * The settings screen — a plain full-screen back-stack destination pushed on top of
 * [TodoRoute] and dismissed with back; feature:settings owns the screen + entry.
 */
@Serializable
data object SettingsRoute : NavKey

/**
 * 개인정보 처리 — 처리방침 링크와 화면 이용 기록 스위치가 함께 있는 화면. [SettingsRoute] 위에
 * 얹히는 평범한 백스택 목적지(오버레이 아님); feature:settings가 화면 + entry를 소유한다.
 */
@Serializable
data object PrivacyRoute : NavKey
