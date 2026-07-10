package com.untangle.core.navigation

import androidx.navigation3.runtime.NavKey
import kotlinx.serialization.Serializable

/**
 * Top-level destination keys. These are the only navigation contract shared
 * across features — features emit them via an `onNavigate: (NavKey) -> Unit`
 * callback and never reference each other directly.
 *
 * One-tab navigation: the app owns a single back stack whose sole start
 * destination is [TodoRoute] (home). [SettingsRoute] is an ordinary back-stack
 * destination pushed on top of home (navigation-conventions §A "shape 1" — a
 * full-screen page you leave with back), so [Navigator.navigate] routes it through
 * the generic bring-to-front / push branches with no special casing. [ChatRoute],
 * by contrast, is **not** a back-stack destination — it is an overlay key: the
 * app's router intercepts it and opens an app-owned ModalBottomSheet (feature:chat
 * supplies the content), so [ChatRoute] is never added to the back stack.
 */
@Serializable
data object TodoRoute : NavKey

@Serializable
data class ChatRoute(val itemId: String? = null) : NavKey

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
