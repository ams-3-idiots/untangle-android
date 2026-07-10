package com.untangle.core.navigation

import androidx.navigation3.runtime.NavKey
import kotlinx.serialization.Serializable

/**
 * Top-level destination keys. These are the only navigation contract shared
 * across features — features emit them via an `onNavigate: (NavKey) -> Unit`
 * callback and never reference each other directly.
 *
 * One-tab navigation: the app owns a single back stack rooted at [TodoRoute]
 * (home). [ArchiveRoute] (보관함) is a second **back-stack destination** — a
 * full-screen page reached from the home hamburger menu, popped by back. It rides
 * the default `Navigator.navigate` push / bring-to-front branch, so no navigator
 * change is needed to add it (#99). [ChatRoute] is **not** a back-stack destination
 * — it is an overlay key. The app's router intercepts it and opens an app-owned
 * ModalBottomSheet (feature:chat supplies the content), so [ChatRoute] is never
 * added to the back stack.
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

@Serializable
data class ChatRoute(val itemId: String? = null) : NavKey
