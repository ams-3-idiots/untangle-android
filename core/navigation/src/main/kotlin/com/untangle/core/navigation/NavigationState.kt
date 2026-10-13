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
import com.untangle.core.navigation.key.ChatRoute
import com.untangle.core.navigation.key.SplashRoute
import com.untangle.core.navigation.key.TodoRoute
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.UUID

private val processToken = UUID.randomUUID().toString()

/**
 * fresh 백스택은 [SplashRoute]에서 시작하고, 제품 루트 [TodoRoute]는 [startKey]로 유지된다.
 */
class NavigationState internal constructor(
    val backStack: NavBackStack<NavKey>,
    private val chatOverlayState: MutableState<ChatRoute?>,
) {
    /**
     * `null`이 두 겹이다 — **바깥**(`chatOverlay == null`)은 닫힘, **안쪽**
     * (`chatOverlay.itemId == null`)은 빈 대화로 **열림**.
     */
    var chatOverlay: ChatRoute?
        get() = chatOverlayState.value
        internal set(value) {
            chatOverlayState.value = value
        }

    val startKey: NavKey get() = TodoRoute

    val currentKey: NavKey? get() = backStack.lastOrNull()
}

@Composable
fun rememberNavigationState(): NavigationState {
    val backStack = rememberNavBackStack(*initialBackStackKeys())
    val chatOverlay = rememberSaveable(saver = ChatOverlaySaver) { mutableStateOf<ChatRoute?>(null) }
    val savedProcessToken = rememberSaveable { mutableStateOf(processToken) }
    applyProcessRestorePolicy(
        backStack = backStack,
        chatOverlayState = chatOverlay,
        savedProcessTokenState = savedProcessToken,
        currentProcessToken = processToken,
    )
    return remember(backStack) {
        NavigationState(
            backStack = backStack,
            chatOverlayState = chatOverlay,
        )
    }
}

internal fun initialBackStackKeys(): Array<NavKey> = arrayOf(SplashRoute)

internal fun applyProcessRestorePolicy(
    backStack: NavBackStack<NavKey>,
    chatOverlayState: MutableState<ChatRoute?>,
    savedProcessTokenState: MutableState<String>,
    currentProcessToken: String,
) {
    if (savedProcessTokenState.value == currentProcessToken) return

    if (backStack.lastOrNull() != SplashRoute) {
        backStack.add(SplashRoute)
        chatOverlayState.value = null
    }
    savedProcessTokenState.value = currentProcessToken
}

/**
 * [ChatRoute]는 kotlinx `@Serializable`이지 `Parcelable`/`java.io.Serializable`이 아니라
 * 기본 autoSaver가 Bundle에 담지 못한다 — JSON 문자열로 저장해 프로세스 데스를 넘긴다.
 */
private val ChatOverlaySaver: Saver<MutableState<ChatRoute?>, String> = Saver(
    save = { state -> state.value?.let { Json.encodeToString(it) } },
    restore = { encoded -> mutableStateOf<ChatRoute?>(Json.decodeFromString<ChatRoute>(encoded)) },
)
