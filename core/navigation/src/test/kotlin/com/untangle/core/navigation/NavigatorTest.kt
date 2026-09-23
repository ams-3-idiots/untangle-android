package com.untangle.core.navigation

import androidx.compose.runtime.mutableStateOf
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class NavigatorTest {

    private fun navigator() = Navigator(
        NavigationState(
            backStack = NavBackStack<NavKey>(TodoRoute),
            chatOverlayState = mutableStateOf(null),
            pendingTodoState = mutableStateOf(null),
            pendingAddTodoState = mutableStateOf(false),
            pendingDismissTodoSheetsState = mutableStateOf(false),
        ),
    )

    @Test
    fun requestOpenTodo_recordsIdAndReturnsHome() {
        val navigator = navigator()
        navigator.navigate(ChatRoute("chat-task"))
        navigator.navigate(SettingsRoute)

        navigator.requestOpenTodo("a")

        assertThat(navigator.state.pendingTodoId).isEqualTo("a")
        assertThat(navigator.state.backStack).containsExactly(TodoRoute)
        assertThat(navigator.state.chatOverlay).isNull()
    }

    @Test
    fun consumePendingTodo_clearsId() {
        val navigator = navigator()
        navigator.requestOpenTodo("a")

        navigator.consumePendingTodo()

        assertThat(navigator.state.pendingTodoId).isNull()
    }

    @Test
    fun consumePendingTodo_twice_doesNotRevive() {
        val navigator = navigator()
        navigator.requestOpenTodo("a")

        navigator.consumePendingTodo()
        navigator.consumePendingTodo()

        assertThat(navigator.state.pendingTodoId).isNull()
    }

    @Test
    fun requestAddTodo_raisesTheSignalAndReturnsHome() {
        val navigator = navigator()
        navigator.navigate(ChatRoute("chat-task"))
        navigator.navigate(SettingsRoute)

        navigator.requestAddTodo()

        assertThat(navigator.state.pendingAddTodo).isTrue()
        assertThat(navigator.state.backStack).containsExactly(TodoRoute)
        assertThat(navigator.state.chatOverlay).isNull()
    }

    @Test
    fun requestHome_returnsHomeAndRequestsTodoSheetsToClose() {
        val navigator = navigator()
        navigator.navigate(ChatRoute("chat-task"))
        navigator.navigate(SettingsRoute)

        navigator.requestHome()

        assertThat(navigator.state.backStack).containsExactly(TodoRoute)
        assertThat(navigator.state.chatOverlay).isNull()
        assertThat(navigator.state.pendingDismissTodoSheets).isTrue()
    }

    @Test
    fun consumePendingAddTodo_clearsTheSignal_andItDoesNotRevive() {
        val navigator = navigator()
        navigator.requestAddTodo()

        navigator.consumePendingAddTodo()
        navigator.consumePendingAddTodo()

        assertThat(navigator.state.pendingAddTodo).isFalse()
    }

    @Test
    fun addTodoSignal_isSeparateFromTheTodoSignal() {
        val navigator = navigator()

        navigator.requestOpenTodo("a")

        assertThat(navigator.state.pendingAddTodo).isFalse()
    }

    @Test
    fun newestExternalRequest_replacesEveryOlderRequest() {
        val navigator = navigator()

        navigator.requestOpenTodo("old")
        navigator.requestAddTodo()
        assertThat(navigator.state.pendingTodoId).isNull()
        assertThat(navigator.state.pendingAddTodo).isTrue()
        assertThat(navigator.state.pendingDismissTodoSheets).isFalse()

        navigator.requestHome()
        assertThat(navigator.state.pendingTodoId).isNull()
        assertThat(navigator.state.pendingAddTodo).isFalse()
        assertThat(navigator.state.pendingDismissTodoSheets).isTrue()

        navigator.requestOpenTodo("new")
        assertThat(navigator.state.pendingTodoId).isEqualTo("new")
        assertThat(navigator.state.pendingAddTodo).isFalse()
        assertThat(navigator.state.pendingDismissTodoSheets).isFalse()
    }
}
