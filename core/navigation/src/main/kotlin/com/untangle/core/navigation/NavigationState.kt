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

/** 계획 탭의 오늘로 들어오는 외부 요청. [Add]는 오늘을 고르고 시작 시각 없는 추가 시트까지 연다. */
enum class PlanTodayRequest { Open, Add }

/**
 * [TodoRoute]에 뿌리내린 **단일** 백스택 + 오버레이 하나. 오버레이의 가시성과 인자를 nullable
 * 필드 하나로 접어 "닫혔는데 itemId가 남은" 상태를 **표현 불가능**하게 만든다.
 * 불변식 정본: navigation-conventions 스킬 · core/navigation/CLAUDE.md.
 */
class NavigationState internal constructor(
    val backStack: NavBackStack<NavKey>,
    private val chatOverlayState: MutableState<ChatRoute?>,
    private val pendingTodoState: MutableState<String?>,
    private val pendingPlanTodoState: MutableState<String?>,
    private val pendingPlanTodayState: MutableState<PlanTodayRequest?>,
    private val pendingAddTodoState: MutableState<Boolean>,
    private val pendingDismissTodoSheetsState: MutableState<Boolean>,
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

    var pendingTodoId: String?
        get() = pendingTodoState.value
        internal set(value) {
            pendingTodoState.value = value
        }

    var pendingPlanTodoId: String?
        get() = pendingPlanTodoState.value
        internal set(value) {
            pendingPlanTodoState.value = value
        }

    var pendingPlanToday: PlanTodayRequest?
        get() = pendingPlanTodayState.value
        internal set(value) {
            pendingPlanTodayState.value = value
        }

    /** "할 일 탭 추가 시트를 열어라" 신호. 홈 진입점이 한 번 소비하고 비운다. 생산자가 없어도 Chat 자동 열기 조건이 읽는다. */
    var pendingAddTodo: Boolean
        get() = pendingAddTodoState.value
        internal set(value) {
            pendingAddTodoState.value = value
        }

    var pendingDismissTodoSheets: Boolean
        get() = pendingDismissTodoSheetsState.value
        internal set(value) {
            pendingDismissTodoSheetsState.value = value
        }

    val startKey: NavKey get() = TodoRoute

    val currentKey: NavKey? get() = backStack.lastOrNull()
}

@Composable
fun rememberNavigationState(): NavigationState {
    val backStack = rememberNavBackStack(TodoRoute)
    val chatOverlay = rememberSaveable(saver = ChatOverlaySaver) { mutableStateOf<ChatRoute?>(null) }
    val pendingTodoId = rememberSaveable { mutableStateOf<String?>(null) }
    val pendingPlanTodoId = rememberSaveable { mutableStateOf<String?>(null) }
    val pendingPlanToday = rememberSaveable { mutableStateOf<PlanTodayRequest?>(null) }
    val pendingAddTodo = rememberSaveable { mutableStateOf(false) }
    val pendingDismissTodoSheets = rememberSaveable { mutableStateOf(false) }
    return remember(backStack) {
        NavigationState(
            backStack = backStack,
            chatOverlayState = chatOverlay,
            pendingTodoState = pendingTodoId,
            pendingPlanTodoState = pendingPlanTodoId,
            pendingPlanTodayState = pendingPlanToday,
            pendingAddTodoState = pendingAddTodo,
            pendingDismissTodoSheetsState = pendingDismissTodoSheets,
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
