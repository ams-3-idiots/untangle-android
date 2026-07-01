package com.untangle.core.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.navigation3.runtime.NavKey

/**
 * Plain (non-Composable) façade for mutating [NavigationState].
 *
 * Mirrors Now in Android's `Navigator` — a thin object owning the navigation
 * verbs — but **collapsed to Untangle's one-tab topology**. NIA distinguishes
 * top-level destinations, their sub-stacks and a start key; because we have a
 * single stack + one overlay we drop all of that. What remains:
 *  - [navigate] pushes onto (or re-orders / clears) the single back stack, and
 *    intercepts [ChatRoute] into the overlay instead of the stack.
 *  - [goBack] closes the overlay first, then pops the stack, and no-ops at home
 *    (system back is left to take over — we never throw).
 *
 * Hand `::navigate` to features (the neutral `(NavKey) -> Unit` callback) and
 * keep [goBack] / [dismissChat] for the app shell.
 */
class Navigator(val state: NavigationState) {

    /**
     * Route [key] to its destination:
     *  - [ChatRoute] → open the Chat **overlay** (never touches the back stack),
     *    carrying its [ChatRoute.itemId]. Preserves the app's prior behaviour.
     *  - [NavigationState.startKey] (home / [TodoRoute]) → clear back to the root
     *    so home shows a single entry (NIA's `clearSubStack`). No-op if already
     *    at the root.
     *  - already on the stack → surface it to the top (remove + re-add; NIA's
     *    `goToKey`) so a destination is never duplicated.
     *  - otherwise → push it on top.
     */
    fun navigate(key: NavKey) {
        when {
            // Store the whole ChatRoute (smart-cast) — carries visibility + itemId in one field.
            key is ChatRoute -> state.chatOverlay = key

            key == state.startKey -> {
                // Return home: drop everything stacked above the root TodoRoute.
                while (state.backStack.size > 1) {
                    state.backStack.removeLastOrNull()
                }
            }

            key in state.backStack -> {
                // Move an existing destination to the top without duplicating it.
                state.backStack.remove(key)
                state.backStack.add(key)
            }

            else -> state.backStack.add(key)
        }
    }

    /**
     * Handle an "up" / back gesture:
     *  - overlay visible → just close it.
     *  - at home (stack size ≤ 1) → do nothing and let the system handle back
     *    (exit the app). Deliberately does **not** throw, unlike NIA at its
     *    start destination.
     *  - otherwise → pop the top destination.
     */
    fun goBack() {
        when {
            state.chatOverlay != null -> state.chatOverlay = null
            state.backStack.size <= 1 -> Unit
            else -> state.backStack.removeLastOrNull()
        }
    }

    /**
     * Close the Chat overlay (e.g. on sheet dismiss). Clearing the single
     * [NavigationState.chatOverlay] field drops visibility **and** its itemId
     * argument atomically — no illegal "closed but item lingers" state.
     */
    fun dismissChat() {
        state.chatOverlay = null
    }
}

/**
 * Remembers a [Navigator] wrapping a [rememberNavigationState]. This is the
 * single entry point the app shell uses to drive navigation.
 */
@Composable
fun rememberNavigator(): Navigator {
    val state = rememberNavigationState()
    return remember(state) { Navigator(state) }
}
