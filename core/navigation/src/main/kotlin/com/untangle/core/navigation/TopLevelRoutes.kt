package com.untangle.core.navigation

import androidx.navigation3.runtime.NavKey
import kotlinx.serialization.Serializable

/**
 * Top-level destination keys. These are the only navigation contract shared
 * across features — features emit them via an `onNavigate: (NavKey) -> Unit`
 * callback and never reference each other directly.
 *
 * One-tab navigation: the app owns a single back stack whose sole start
 * destination is [TodoRoute] (home). [ArchiveRoute] (보관함) and [SettingsRoute]
 * are ordinary **back-stack destinations** — full-screen pages reached from the
 * home hamburger menu and popped by back (navigation-conventions §A "shape 1").
 * They ride the default `Navigator.navigate` push / bring-to-front branch, so no
 * navigator change is needed to add them (#99, #91). [ChatRoute], by contrast, is
 * **not** a back-stack destination — it is an overlay key: the app's router
 * intercepts it and opens an app-owned ModalBottomSheet (feature:chat supplies the
 * content), so [ChatRoute] is never added to the back stack.
 */
@Serializable
data object TodoRoute : NavKey

/**
 * 보관함 — the archived-tasks page. A back-stack destination (not an overlay): the
 * home header's hamburger menu navigates here, and back returns to home. feature:todo
 * owns the screen (`archiveEntry`); the app registers it in the NavDisplay.
 */
@Serializable
data object ArchiveRoute : NavKey

/**
 * 챗 오버레이를 **특정 모드로 바로 열기** 위한 중립 키 (#141 — Revisit의 [오늘 할 일 정하기]).
 *
 * 모드 enum 자체(`ChatMode` 4종)는 feature:chat의 `internal` 소유물이라 여기 둘 수 없다. 그래서
 * 이 모듈에는 **진입 지점**만 두고(피처가 서로를 모르는 채 교환할 수 있는 최소 어휘), 실제 모드
 * 매핑은 feature:chat이 자기 안에서 한다 — `core:navigation`이 피처를 모른다는 규칙(§1.1)을
 * 깨지 않으면서 "어느 플로우로 열지"를 전달하는 유일한 방법이다. 필요한 진입점이 늘면 여기에
 * 상수를 추가한다(피처가 `when`으로 받으므로 매핑 누락은 컴파일 에러).
 */
@Serializable
enum class ChatStartMode { BRAIN_DUMP }

/**
 * The chat overlay key. Not a back-stack destination — the app's router intercepts it and opens an
 * app-owned ModalBottomSheet whose content is feature:chat's `ChatSheet`.
 *
 * @param itemId 쪼개기 컨텍스트로 열 때의 대상 할 일 id(UUID, §5 (b)); null = 새 대화.
 * @param startMode 열자마자 진입할 플로우 (#141); **null = 기존 동작**(인사 + 4모드 칩 대기). 두
 *   인자는 서로 배타적이다 — [itemId]가 있으면 쪼개기 컨텍스트 진입이 우선이고 [startMode]는
 *   무시된다(feature:chat의 진입 처리 참조).
 */
@Serializable
data class ChatRoute(
    val itemId: String? = null,
    val startMode: ChatStartMode? = null,
) : NavKey

/**
 * The settings screen — a plain full-screen back-stack destination (not an overlay).
 * Pushed on top of [TodoRoute] via `onNavigate(SettingsRoute)` and dismissed with
 * back; feature:settings owns the screen + entry, the app registers its `entryProvider`
 * entry (navigation-conventions §A "새 화면 추가 — shape 1"). No [Navigator] change is
 * needed: a non-[ChatRoute] key that isn't the start key falls through to the generic
 * push / bring-to-front branches.
 */
@Serializable
data object SettingsRoute : NavKey
