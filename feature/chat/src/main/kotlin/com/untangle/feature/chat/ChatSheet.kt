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
 * @param itemId optional todo this chat was opened for (null = a fresh conversation). A non-null id
 *   is **the target todo's id** (§5 (b) 쪼개기 진입): it is handed to the ViewModel once via
 *   [ChatContract.Intent.Enter] so Split is auto-selected — the ViewModel looks the id up in Room to
 *   resolve the target task's title for the context card (the overlay is not a NavDisplay entry, so
 *   there is no SavedStateHandle carrying it). Committed subtasks are filed under this id.
 * @param onShowMessage host callback to surface a snackbar (담기 confirmation) [#84].
 * @param onDismiss host callback to close the sheet.
 */
@Composable
fun ChatSheet(
    itemId: String?,
    onShowMessage: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val viewModel: ChatViewModel = hiltViewModel()
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    LaunchedEffect(viewModel) {
        // One-time init (guarded in the ViewModel) — context-aware Split when itemId != null.
        viewModel.handleIntent(ChatContract.Intent.Enter(itemId))
        viewModel.sideEffect.collect { effect ->
            when (effect) {
                is ChatContract.SideEffect.CommitDone -> {
                    onShowMessage(effect.message)
                    onDismiss()
                }
                ChatContract.SideEffect.Dismiss -> onDismiss()
            }
        }
    }

    ChatScreen(
        state = state,
        onIntent = viewModel::handleIntent,
    )
}
