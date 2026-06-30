package com.untangle.core.navigation

import androidx.navigation3.runtime.NavKey
import kotlinx.serialization.Serializable

/**
 * Top-level destination keys. These are the only navigation contract shared
 * across features — features emit them via an `onNavigate: (NavKey) -> Unit`
 * callback and never reference each other directly.
 *
 * One-tab navigation: the app owns a single back stack whose destinations are
 * [TodoRoute] (home) and [InboxRoute] (the todo archive). [ChatRoute] is **not**
 * a back-stack destination — it is an overlay key. The app's router intercepts it
 * and opens an app-owned ModalBottomSheet (feature:chat supplies the content),
 * so [ChatRoute] is never added to the back stack.
 */
@Serializable
data object TodoRoute : NavKey

@Serializable
data object InboxRoute : NavKey

@Serializable
data class ChatRoute(val itemId: String? = null) : NavKey
