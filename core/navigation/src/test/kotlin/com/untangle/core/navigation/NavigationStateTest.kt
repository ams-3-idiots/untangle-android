package com.untangle.core.navigation

import androidx.compose.runtime.MutableState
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
        val fixture = fixture()

        assertThat(fixture.state.backStack).containsExactly(SplashRoute)
    }

    @Test
    fun sameProcessToken_keepsRestoredBackStackAndChat() {
        val chat = ChatRoute(itemId = "task")
        val fixture = fixture(
            backStack = NavBackStack(TodoRoute, SettingsRoute),
            chatOverlay = chat,
        )

        assertThat(fixture.state.backStack).containsExactly(TodoRoute, SettingsRoute).inOrder()
        assertThat(fixture.state.chatOverlay).isEqualTo(chat)
        assertThat(fixture.savedProcessToken.value).isEqualTo(CURRENT_PROCESS_TOKEN)
    }

    @Test
    fun differentProcessToken_appendsSplashClosesChatAndUpdatesSavedToken() {
        val fixture = fixture(
            backStack = NavBackStack(TodoRoute, SettingsRoute),
            chatOverlay = ChatRoute(itemId = "task"),
            savedProcessToken = "previous-process",
        )

        assertThat(fixture.state.backStack)
            .containsExactly(TodoRoute, SettingsRoute, SplashRoute)
            .inOrder()
        assertThat(fixture.state.chatOverlay).isNull()
        assertThat(fixture.savedProcessToken.value).isEqualTo(CURRENT_PROCESS_TOKEN)
    }

    @Test
    fun differentProcessToken_whenSplashIsTop_keepsStackAndChatWithoutDuplicate() {
        val chat = ChatRoute(itemId = "task")
        val fixture = fixture(
            backStack = NavBackStack(TodoRoute, SplashRoute),
            chatOverlay = chat,
            savedProcessToken = "previous-process",
        )

        assertThat(fixture.state.backStack).containsExactly(TodoRoute, SplashRoute).inOrder()
        assertThat(fixture.state.chatOverlay).isEqualTo(chat)
        assertThat(fixture.savedProcessToken.value).isEqualTo(CURRENT_PROCESS_TOKEN)
    }

    private fun fixture(
        backStack: NavBackStack<NavKey> = NavBackStack(*initialBackStackKeys()),
        chatOverlay: ChatRoute? = null,
        savedProcessToken: String = CURRENT_PROCESS_TOKEN,
    ): Fixture {
        val chatOverlayState = mutableStateOf(chatOverlay)
        val savedProcessTokenState = mutableStateOf(savedProcessToken)
        applyProcessRestorePolicy(
            backStack = backStack,
            chatOverlayState = chatOverlayState,
            savedProcessTokenState = savedProcessTokenState,
            currentProcessToken = CURRENT_PROCESS_TOKEN,
        )
        return Fixture(
            state = NavigationState(backStack, chatOverlayState),
            savedProcessToken = savedProcessTokenState,
        )
    }

    private data class Fixture(
        val state: NavigationState,
        val savedProcessToken: MutableState<String>,
    )

    private companion object {
        const val CURRENT_PROCESS_TOKEN = "current-process"
    }
}
