package com.untangle.core.navigation

import androidx.navigation3.runtime.NavKey
import kotlinx.serialization.Serializable

/**
 * Top-level destination keys. These are the only navigation contract shared
 * across features — features emit them via an `onNavigate: (NavKey) -> Unit`
 * callback and never reference each other directly.
 */
@Serializable
data object InboxRoute : NavKey

@Serializable
data object ChatRoute : NavKey

@Serializable
data object TodoRoute : NavKey
