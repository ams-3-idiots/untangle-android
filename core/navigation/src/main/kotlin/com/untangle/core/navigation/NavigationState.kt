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
 * Observable holder for the app's navigation state — a **single** [backStack] rooted at
 * [TodoRoute] (one-tab) plus exactly one overlay, [chatOverlay]. Folding overlay visibility
 * and argument into one nullable field makes a "closed yet an item id lingers" state
 * **unrepresentable**. Mutated only through [Navigator] (setter `internal`); construct via
 * [rememberNavigationState]. 불변식 정본: navigation-conventions 스킬 · core/navigation/CLAUDE.md.
 */
class NavigationState internal constructor(
    /** The single, home-rooted back stack. Owns the Nav3 destinations. */
    val backStack: NavBackStack<NavKey>,
    private val chatOverlayState: MutableState<ChatRoute?>,
) {
    /**
     * The Chat overlay's route, or `null` when the overlay is **closed**. Two distinct layers
     * of `null`: **outer** (`chatOverlay == null`) → closed; **inner** (`chatOverlay.itemId
     * == null`) → **open** on a blank chat (FAB entry). Read freely; mutate only through [Navigator].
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
 * Remembers a [NavigationState] across recompositions/config changes: the back stack via
 * [rememberNavBackStack] (already saveable), the overlay via [rememberSaveable] +
 * [ChatOverlaySaver] so the Chat sheet **and its item id** survive rotation / process death;
 * [remember] keyed on the back-stack instance keeps the wrapper identity stable.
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
 * Persists the Chat overlay [MutableState] for [rememberSaveable]. [ChatRoute] is kotlinx
 * `@Serializable` — **not** `Parcelable`/`java.io.Serializable` — so the default autoSaver
 * cannot Bundle it; the open route is saved as a JSON string instead (`null` = 저장 안 함).
 */
private val ChatOverlaySaver: Saver<MutableState<ChatRoute?>, String> = Saver(
    save = { state -> state.value?.let { Json.encodeToString(it) } },
    restore = { encoded -> mutableStateOf<ChatRoute?>(Json.decodeFromString<ChatRoute>(encoded)) },
)
