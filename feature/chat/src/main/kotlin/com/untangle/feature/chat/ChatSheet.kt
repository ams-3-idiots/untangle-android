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
 * navigation **leaf**: it is rendered as the *content* of an app-owned
 * ModalBottomSheet (NIA SettingsDialog style), not as a NavDisplay entry. The app
 * owns the sheet state; chat never owns a back stack and never references another
 * feature. The single outward signal is [onDismiss].
 *
 * Stateful: obtains [ChatViewModel] via Hilt, subscribes to `uiState`, collects the
 * one-shot `Dismiss` effect, and renders the stateless [ChatScreen]. Route-only-
 * public rule preserved — everything under `presentation/` stays `internal`.
 *
 * @param itemId optional item the chat is opened for (null = a fresh conversation).
 *   Chat is a mock with no data layer, so the id is not resolved to a title here; the
 *   context defaults to the design's P1 todo. The parameter is kept for the app's
 *   `ChatRoute.itemId` contract and future data wiring.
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
