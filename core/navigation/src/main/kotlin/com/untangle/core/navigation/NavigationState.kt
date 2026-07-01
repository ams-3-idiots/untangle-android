package com.untangle.core.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.rememberNavBackStack

/**
 * Observable holder for the app's navigation state.
 *
 * Untangle is a **one-tab** app. Unlike Now in Android — which models several
 * independent top-level stacks plus a per-tab sub-stack (and thus tracks a start
 * key / current top-level key) — we keep a **single** [backStack] rooted at
 * [TodoRoute] (home). There is no "current top-level destination" concept here;
 * every push simply grows that one stack.
 *
 * On top of that single stack sits exactly one **overlay**: Chat. It is
 * deliberately *not* a back-stack destination — the app renders it as a
 * ModalBottomSheet — so its visibility ([isChatVisible]) and argument
 * ([chatItemId]) live here as observable snapshot state rather than as a
 * [NavKey] pushed onto [backStack].
 *
 * State is mutated only through [Navigator]; the setters are `internal`, so the
 * app may *read* this state but must go through the navigator to change it.
 * Construct via [rememberNavigationState] rather than directly.
 */
class NavigationState internal constructor(
    /** The single, home-rooted back stack. Owns the Nav3 destinations. */
    val backStack: NavBackStack<NavKey>,
    private val chatVisibleState: MutableState<Boolean>,
    private val chatItemIdState: MutableState<String?>,
) {
    /** Whether the Chat overlay (ModalBottomSheet) is currently shown. */
    var isChatVisible: Boolean
        get() = chatVisibleState.value
        internal set(value) {
            chatVisibleState.value = value
        }

    /** The item the Chat overlay was opened for, or `null` for a blank chat. */
    var chatItemId: String?
        get() = chatItemIdState.value
        internal set(value) {
            chatItemIdState.value = value
        }

    /** The home destination that always sits at the bottom of [backStack]. */
    val startKey: NavKey get() = TodoRoute

    /** The destination currently on top of [backStack], or `null` if empty. */
    val currentKey: NavKey? get() = backStack.lastOrNull()
}

/**
 * Remembers a [NavigationState] across recompositions and configuration changes.
 *
 * - The back stack comes from [rememberNavBackStack], which is already saveable.
 * - The two overlay values are held in [rememberSaveable] snapshot state so the
 *   Chat sheet survives rotation / process death.
 * - [remember] keyed on the stable back-stack instance keeps the wrapper object
 *   identity stable across recompositions.
 */
@Composable
fun rememberNavigationState(): NavigationState {
    val backStack = rememberNavBackStack(TodoRoute)
    val chatVisible = rememberSaveable { mutableStateOf(false) }
    val chatItemId = rememberSaveable { mutableStateOf<String?>(null) }
    return remember(backStack) {
        NavigationState(
            backStack = backStack,
            chatVisibleState = chatVisible,
            chatItemIdState = chatItemId,
        )
    }
}
