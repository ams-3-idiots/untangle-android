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
 * [TodoRoute]에 뿌리내린 **단일** 백스택 + 오버레이 하나. 오버레이의 가시성과 인자를 nullable
 * 필드 하나로 접어 "닫혔는데 itemId가 남은" 상태를 **표현 불가능**하게 만든다.
 * 불변식 정본: navigation-conventions 스킬 · core/navigation/CLAUDE.md.
 */
class NavigationState internal constructor(
    val backStack: NavBackStack<NavKey>,
    private val chatOverlayState: MutableState<ChatRoute?>,
    private val pendingTodoState: MutableState<String?>,
) {
    /**
     * `null`이 두 겹이다 — **바깥**(`chatOverlay == null`)은 닫힘, **안쪽**
     * (`chatOverlay.itemId == null`)은 빈 대화로 **열림**(FAB 진입).
     */
    var chatOverlay: ChatRoute?
        get() = chatOverlayState.value
        internal set(value) {
            chatOverlayState.value = value
        }

    val isChatVisible: Boolean get() = chatOverlay != null

    /** 홈 밖에서 들어온 상세 열기 요청. `null`이면 요청 없음 — id 하나가 가시성까지 겸한다. */
    var pendingTodoId: String?
        get() = pendingTodoState.value
        internal set(value) {
            pendingTodoState.value = value
        }

    val startKey: NavKey get() = TodoRoute

    val currentKey: NavKey? get() = backStack.lastOrNull()
}

@Composable
fun rememberNavigationState(): NavigationState {
    val backStack = rememberNavBackStack(TodoRoute)
    val chatOverlay = rememberSaveable(saver = ChatOverlaySaver) { mutableStateOf<ChatRoute?>(null) }
    // String은 기본 autoSaver가 Bundle에 담는다 — ChatOverlaySaver 같은 커스텀 Saver가 필요 없다.
    val pendingTodoId = rememberSaveable { mutableStateOf<String?>(null) }
    return remember(backStack) {
        NavigationState(
            backStack = backStack,
            chatOverlayState = chatOverlay,
            pendingTodoState = pendingTodoId,
        )
    }
}

/**
 * [ChatRoute]는 kotlinx `@Serializable`이지 `Parcelable`/`java.io.Serializable`이 아니라
 * 기본 autoSaver가 Bundle에 담지 못한다 — JSON 문자열로 저장해 프로세스 데스를 넘긴다.
 */
private val ChatOverlaySaver: Saver<MutableState<ChatRoute?>, String> = Saver(
    save = { state -> state.value?.let { Json.encodeToString(it) } },
    restore = { encoded -> mutableStateOf<ChatRoute?>(Json.decodeFromString<ChatRoute>(encoded)) },
)
