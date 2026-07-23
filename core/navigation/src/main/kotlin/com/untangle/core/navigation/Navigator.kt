package com.untangle.core.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.navigation3.runtime.NavKey

/**
 * Plain (non-Composable) façade owning the navigation verbs — the **only** place that mutates
 * [NavigationState] and the only place that knows Chat is an overlay rather than a back-stack
 * destination. Hand `::navigate` to features (the neutral `(NavKey) -> Unit` callback);
 * [goBack] / [dismissChat] are for the app shell. 불변식 정본: navigation-conventions 스킬.
 */
class Navigator(val state: NavigationState) {

    /**
     * Route [key] to its destination:
     *  - [ChatRoute] → open the Chat **overlay** (never touches the back stack).
     *  - [NavigationState.startKey] (home) → clear back to the root (no-op if already there).
     *  - already on the stack → surface it to the top (remove + re-add) so a destination is
     *    never duplicated.
     *  - otherwise → push it on top.
     */
    fun navigate(key: NavKey) {
        when {
            key is ChatRoute -> state.chatOverlay = key

            key == state.startKey -> {
                while (state.backStack.size > 1) {
                    state.backStack.removeLastOrNull()
                }
            }

            key in state.backStack -> {
                state.backStack.remove(key)
                state.backStack.add(key)
            }

            else -> state.backStack.add(key)
        }
    }

    /**
     * Handle an "up" / back gesture: overlay visible → just close it; at home (stack size ≤ 1)
     * → no-op so the system handles back (exit the app) — deliberately never throws;
     * otherwise → pop the top destination.
     */
    fun goBack() {
        when {
            state.chatOverlay != null -> state.chatOverlay = null
            state.backStack.size <= 1 -> Unit
            else -> state.backStack.removeLastOrNull()
        }
    }

    /**
     * Close the Chat overlay. Clearing the single nullable field drops visibility **and**
     * its itemId argument atomically — no illegal "closed but item lingers" state.
     */
    fun dismissChat() {
        state.chatOverlay = null
    }
}

/** Remembers a [Navigator] wrapping a [rememberNavigationState] — the app shell's single entry point. */
@Composable
fun rememberNavigator(): Navigator {
    val state = rememberNavigationState()
    return remember(state) { Navigator(state) }
}
