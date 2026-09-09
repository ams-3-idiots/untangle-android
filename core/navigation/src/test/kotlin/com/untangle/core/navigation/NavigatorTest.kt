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
        ),
    )

    @Test
    fun requestOpenTodo_recordsIdAndReturnsHome() {
        val navigator = navigator()
        navigator.navigate(SettingsRoute)

        navigator.requestOpenTodo("a")

        assertThat(navigator.state.pendingTodoId).isEqualTo("a")
        assertThat(navigator.state.backStack).containsExactly(TodoRoute)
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
}
