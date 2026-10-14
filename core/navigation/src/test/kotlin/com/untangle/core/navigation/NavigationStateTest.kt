package com.untangle.core.navigation

import androidx.compose.runtime.mutableStateOf
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import com.google.common.truth.Truth.assertThat
import com.untangle.core.navigation.key.ChatRoute
import com.untangle.core.navigation.key.SettingsRoute
import com.untangle.core.navigation.key.SplashRoute
import com.untangle.core.navigation.key.TodoRoute
import org.junit.Test

class NavigationStateTest {

    @Test
    fun freshBackStack_startsWithSplashOnly() {
        val navigator = navigator(NavBackStack(*initialBackStackKeys()))

        NavigationStartupViewModel().initialize(navigator)

        assertThat(navigator.state.backStack).containsExactly(SplashRoute)
    }

    @Test
    fun retainedViewModel_keepsRestoredBackStackAndChat() {
        val viewModel = NavigationStartupViewModel()
        viewModel.initialize(navigator(NavBackStack(SplashRoute)))
        val chat = ChatRoute(itemId = "task")
        val restored = navigator(NavBackStack(TodoRoute, SettingsRoute), chat)

        viewModel.initialize(restored)

        assertThat(restored.state.backStack).containsExactly(TodoRoute, SettingsRoute).inOrder()
        assertThat(restored.state.chatOverlay).isEqualTo(chat)
    }

    @Test
    fun newViewModel_appendsSplashAndClosesChat() {
        val restored = navigator(
            NavBackStack(TodoRoute, SettingsRoute),
            ChatRoute(itemId = "task"),
        )

        NavigationStartupViewModel().initialize(restored)

        assertThat(restored.state.backStack)
            .containsExactly(TodoRoute, SettingsRoute, SplashRoute).inOrder()
        assertThat(restored.state.chatOverlay).isNull()
    }

    @Test
    fun newViewModel_whenSplashIsTop_keepsStackAndChatWithoutDuplicate() {
        val chat = ChatRoute(itemId = "task")
        val restored = navigator(NavBackStack(TodoRoute, SplashRoute), chat)

        NavigationStartupViewModel().initialize(restored)

        assertThat(restored.state.backStack).containsExactly(TodoRoute, SplashRoute).inOrder()
        assertThat(restored.state.chatOverlay).isEqualTo(chat)
    }

    @Test
    fun initialization_afterLeavingSplash_doesNotReopenIt() {
        val viewModel = NavigationStartupViewModel()
        val navigator = navigator(NavBackStack(SplashRoute))
        viewModel.initialize(navigator)
        navigator.replaceAll(TodoRoute)

        viewModel.initialize(navigator)

        assertThat(navigator.state.backStack).containsExactly(TodoRoute)
    }

    @Test
    fun newViewModel_whenSplashExistsBelowTop_movesItWithoutDuplication() {
        val restored = navigator(NavBackStack(TodoRoute, SplashRoute, SettingsRoute))

        NavigationStartupViewModel().initialize(restored)

        assertThat(restored.state.backStack)
            .containsExactly(TodoRoute, SettingsRoute, SplashRoute).inOrder()
    }

    private fun navigator(
        backStack: NavBackStack<NavKey>,
        chatOverlay: ChatRoute? = null,
    ): Navigator = Navigator(NavigationState(backStack, mutableStateOf(chatOverlay)))
}
