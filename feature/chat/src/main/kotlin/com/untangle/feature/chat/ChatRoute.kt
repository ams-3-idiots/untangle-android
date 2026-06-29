package com.untangle.feature.chat

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import com.untangle.feature.chat.presentation.ChatScreen
import com.untangle.feature.chat.presentation.ChatSideEffect
import com.untangle.feature.chat.presentation.ChatViewModel
import com.untangle.core.navigation.ChatRoute as ChatNavKey

/**
 * Public entry point for the chat feature — the only public composable surface.
 *
 * Stateful: obtains the [ChatViewModel] via Hilt, subscribes to `state`, collects
 * one-shot `effect`s, and renders the stateless [ChatScreen]. Navigation is hoisted
 * through [onNavigate]; this feature owns no back stack and never references another
 * feature.
 */
@Composable
fun ChatRoute(
    onNavigate: (NavKey) -> Unit,
) {
    val viewModel: ChatViewModel = hiltViewModel()
    val state by viewModel.state.collectAsStateWithLifecycle()

    LaunchedEffect(viewModel) {
        viewModel.effect.collect { effect ->
            when (effect) {
                is ChatSideEffect.Navigate -> onNavigate(effect.key)
            }
        }
    }

    ChatScreen(
        state = state,
        onIntent = viewModel::onIntent,
    )
}

/**
 * Registers the chat destination in the app's Nav3 entry provider.
 */
fun EntryProviderScope<NavKey>.chatEntry(onNavigate: (NavKey) -> Unit) {
    entry<ChatNavKey> {
        ChatRoute(onNavigate = onNavigate)
    }
}
