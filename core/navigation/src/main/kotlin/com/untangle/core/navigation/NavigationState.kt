package com.untangle.core.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.rememberNavBackStack
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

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
 * ModalBottomSheet — so it lives here as a single [chatOverlay] snapshot
 * ([ChatRoute]?) rather than as a [NavKey] pushed onto [backStack]. Folding
 * visibility and argument into one nullable field makes a "closed yet an item id
 * lingers" state **unrepresentable**: `null` is the only closed state, and
 * visibility ([isChatVisible]) is *derived* from it.
 *
 * State is mutated only through [Navigator]; the setter is `internal`, so the
 * app may *read* this state but must go through the navigator to change it.
 * Construct via [rememberNavigationState] rather than directly.
 */
class NavigationState internal constructor(
    /** The single, home-rooted back stack. Owns the Nav3 destinations. */
    val backStack: NavBackStack<NavKey>,
    private val chatOverlayState: MutableState<ChatRoute?>,
) {
    /**
     * The Chat overlay's route, or `null` when the overlay is **closed**.
     *
     * A single field folds together "is the sheet shown" and "with what
     * argument". Note the two *distinct layers* of `null` at play:
     *  - **outer** (`chatOverlay == null`) → the overlay is **closed**;
     *  - **inner** (`chatOverlay.itemId == null`) → the overlay is **open** on a
     *    blank chat (FAB entry, no item attached).
     *
     * Read freely; mutate only through [Navigator] (the setter is `internal`).
     */
    var chatOverlay: ChatRoute?
        get() = chatOverlayState.value
        internal set(value) {
            chatOverlayState.value = value
        }

    /** Whether the Chat overlay (ModalBottomSheet) is shown — *derived* from [chatOverlay], never stored. */
    val isChatVisible: Boolean get() = chatOverlay != null

    /** The home destination that always sits at the bottom of [backStack]. */
    val startKey: NavKey get() = TodoRoute

    /** The destination currently on top of [backStack], or `null` if empty. */
    val currentKey: NavKey? get() = backStack.lastOrNull()
}

/**
 * Remembers a [NavigationState] across recompositions and configuration changes.
 *
 * - The back stack comes from [rememberNavBackStack], which is already saveable.
 * - The single overlay value is held in [rememberSaveable] snapshot state (via
 *   [ChatOverlaySaver]) so the Chat sheet **and its item id** survive rotation /
 *   process death, exactly as the previous two-field version did.
 * - [remember] keyed on the stable back-stack instance keeps the wrapper object
 *   identity stable across recompositions.
 */
@Composable
fun rememberNavigationState(): NavigationState {
    val backStack = rememberNavBackStack(TodoRoute)
    val chatOverlay = rememberSaveable(saver = ChatOverlaySaver) { mutableStateOf<ChatRoute?>(null) }
    return remember(backStack) {
        NavigationState(
            backStack = backStack,
            chatOverlayState = chatOverlay,
        )
    }
}

/**
 * Persists the Chat overlay [MutableState] for [rememberSaveable].
 *
 * [ChatRoute] is a kotlinx `@Serializable` data class — which is **not**
 * `java.io.Serializable`/`Parcelable`, so the default autoSaver cannot Bundle it.
 * We therefore serialize the open route to a JSON string (and restore it back);
 * a closed overlay (`null`) saves as nothing and restores to `null`.
 */
private val ChatOverlaySaver: Saver<MutableState<ChatRoute?>, String> = Saver(
    save = { state -> state.value?.let { Json.encodeToString(it) } },
    restore = { encoded -> mutableStateOf<ChatRoute?>(Json.decodeFromString<ChatRoute>(encoded)) },
)
