package com.untangle.feature.chat

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.untangle.feature.chat.presentation.ChatContract
import com.untangle.feature.chat.presentation.ChatScreen
import com.untangle.feature.chat.presentation.ChatViewModel

/**
 * Public surface of the chat feature — the only public composable. Chat is a
 * navigation **leaf**: it is rendered as the *content* of an app-owned bottom sheet
 * (NIA SettingsDialog style), not as a NavDisplay entry. The app owns the sheet state;
 * chat never owns a back stack and never references another feature. The single outward
 * signal is [onDismiss].
 *
 * Stateful: obtains [ChatViewModel] via Hilt, subscribes to `uiState`, collects the
 * one-shot `Dismiss` effect, and renders the stateless [ChatScreen]. Route-only-public
 * rule preserved — everything under `presentation/` stays `internal`.
 *
 * @param itemId optional todo this chat was opened for (null = a fresh conversation). A
 *   non-null id means the user tapped [쪼개기] on a todo (§5 (b)): it is handed to the
 *   ViewModel once via [ChatContract.Intent.Enter] so Split is auto-selected with the
 *   target mounted (the overlay is not a NavDisplay entry, so there is no SavedStateHandle
 *   carrying it). Chat is a mock, so the id is treated as the target's title.
 * @param onDismiss host callback to close the sheet.
 */
@Composable
fun ChatSheet(
    itemId: String?,
    onDismiss: () -> Unit,
) {
    val viewModel: ChatViewModel = hiltViewModel()
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    LaunchedEffect(viewModel) {
        // One-time init (guarded in the ViewModel) — context-aware Split when itemId != null.
        viewModel.handleIntent(ChatContract.Intent.Enter(itemId))
        viewModel.sideEffect.collect { effect ->
            when (effect) {
                ChatContract.SideEffect.Dismiss -> onDismiss()
            }
        }
    }

    ChatScreen(
        state = state,
        onIntent = viewModel::handleIntent,
    )
}
