package com.untangle.core.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.navigation3.runtime.NavKey

/**
 * [NavigationState]를 변이하는 **유일한** 지점이자 Chat이 백스택 목적지가 아니라 오버레이임을
 * 아는 유일한 지점. 불변식 정본: navigation-conventions 스킬.
 */
class Navigator(val state: NavigationState) {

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

    /** 홈(size ≤ 1)에서의 no-op은 의도 — 시스템이 back을 받아 앱을 종료한다(throw 금지). */
    fun goBack() {
        when {
            state.chatOverlay != null -> state.chatOverlay = null
            state.backStack.size <= 1 -> Unit
            else -> state.backStack.removeLastOrNull()
        }
    }

    fun requestOpenTodo(id: String) {
        dismissChat()
        navigate(state.startKey)
        state.pendingTodoId = id
    }

    fun requestHome() {
        dismissChat()
        navigate(state.startKey)
        state.pendingDismissTodoSheets = true
    }

    fun consumePendingTodo() {
        state.pendingTodoId = null
    }

    fun requestAddTodo() {
        dismissChat()
        navigate(state.startKey)
        state.pendingAddTodo = true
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
}

@Composable
fun rememberNavigator(): Navigator {
    val state = rememberNavigationState()
    return remember(state) { Navigator(state) }
}
