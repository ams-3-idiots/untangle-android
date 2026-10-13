package com.untangle.core.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.navigation3.runtime.NavKey

/**
 * [NavigationState]를 변이하는 **유일한** 지점이자 Chat이 백스택 목적지가 아니라 오버레이임을
 * 아는 유일한 지점. 불변식 정본: navigation-conventions 스킬.
 */
class Navigator(val state: NavigationState) {

    /** Chat이 아닌 화면은 언제나 Chat 없이 보이므로, [ChatRoute] 말고는 오버레이를 먼저 닫는다. */
    fun navigate(key: NavKey) {
        if (key is ChatRoute) {
            state.chatOverlay = key
            return
        }
        dismissChat()
        val index = state.backStack.indexOfFirst { it.isSameDestination(key) }
        // 요청 없는 탭 키(하단 탭 이동)가 쌓인 키를 갈아 끼우면 아직 처리하지 않은 요청이 사라진다.
        val next = if (index >= 0 && key is TabRoute && key.request == null) state.backStack[index] else key
        when (index) {
            -1 -> state.backStack.add(next)
            0 -> while (state.backStack.size > 1) state.backStack.removeLastOrNull()
            else -> {
                state.backStack.removeAt(index)
                state.backStack.add(next)
            }
        }
    }

    /** 외부 진입(알림·위젯)의 유일한 이동 경로 — 끝나면 Chat 오버레이는 닫히고 백스택은 루트 하나이거나 루트 위 목적지 하나다. */
    fun openFromOutside(key: NavKey) {
        navigate(state.startKey)
        navigate(key)
    }

    /** 홈(size ≤ 1)에서의 no-op은 의도 — 시스템이 back을 받아 앱을 종료한다(throw 금지). */
    fun goBack() {
        when {
            state.chatOverlay != null -> state.chatOverlay = null
            state.backStack.size <= 1 -> Unit
            else -> state.backStack.removeLastOrNull()
        }
    }

    fun requestOpenTodo(id: String) {
        openFromOutside(state.startKey)
        replacePendingExternalEntry(todoId = id)
    }

    fun requestOpenPlanTodo(id: String) {
        openFromOutside(PlanRoute())
        // 계획 탭 위에서는 할 일 탭 VM이 이 요청을 못 보므로, 홈으로 돌아왔을 때 낡은 시트가 남지 않게 닫기도 함께 세운다.
        replacePendingExternalEntry(planTodoId = id, dismissTodoSheets = true)
    }

    fun requestPlanToday() = requestPlanTodayEntry(PlanTodayRequest.Open)

    fun requestPlanAddToday() = requestPlanTodayEntry(PlanTodayRequest.Add)

    fun requestHome() {
        openFromOutside(state.startKey)
        replacePendingExternalEntry(dismissTodoSheets = true)
    }

    fun consumePendingTodo() {
        state.pendingTodoId = null
    }

    fun consumePendingPlanTodo() {
        state.pendingPlanTodoId = null
    }

    fun consumePendingPlanToday() {
        state.pendingPlanToday = null
    }

    fun requestAddTodo() {
        openFromOutside(state.startKey)
        replacePendingExternalEntry(addTodo = true)
    }

    fun consumePendingAddTodo() {
        state.pendingAddTodo = false
    }

    fun consumePendingDismissTodoSheets() {
        state.pendingDismissTodoSheets = false
    }

    fun dismissChat() {
        state.chatOverlay = null
    }

    private fun requestPlanTodayEntry(request: PlanTodayRequest) {
        openFromOutside(PlanRoute())
        // 계획 탭 위에서는 할 일 탭 VM이 닫기를 못 보므로, 홈으로 돌아왔을 때 낡은 시트가 남지 않게 함께 세운다.
        replacePendingExternalEntry(planToday = request, dismissTodoSheets = true)
    }

    private fun NavKey.isSameDestination(other: NavKey): Boolean =
        if (this is TabRoute) this::class == other::class else this == other

    private fun replacePendingExternalEntry(
        todoId: String? = null,
        planTodoId: String? = null,
        planToday: PlanTodayRequest? = null,
        addTodo: Boolean = false,
        dismissTodoSheets: Boolean = false,
    ) {
        state.pendingTodoId = todoId
        state.pendingPlanTodoId = planTodoId
        state.pendingPlanToday = planToday
        state.pendingAddTodo = addTodo
        state.pendingDismissTodoSheets = dismissTodoSheets
    }
}

@Composable
fun rememberNavigator(): Navigator {
    val state = rememberNavigationState()
    return remember(state) { Navigator(state) }
}
