package com.untangle.feature.chat

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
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
 * Stateful: obtains [ChatViewModel] via Hilt, subscribes to `uiState`, collects the one-shot
 * `ReportDone` effect, and renders the stateless [ChatScreen]. Route-only-public rule preserved —
 * everything under `presentation/` stays `internal`.
 *
 * @param itemId optional todo this chat was opened for (null = a fresh conversation). A non-null id
 *   is **the target todo's id** (§5 (b) 쪼개기 진입): it is handed to the ViewModel once via
 *   [ChatContract.Intent.Enter] so Split is auto-selected — the ViewModel looks the id up in Room to
 *   resolve the target task's title for the context card (the overlay is not a NavDisplay entry, so
 *   there is no SavedStateHandle carrying it). Committed subtasks are filed under this id.
 * @param onboarding this open is the forced onboarding chat (#131 — the app's login gate opens the
 *   sheet with `onboarding = true` until the onboarding run completes). The ViewModel then rebuilds
 *   the transcript from the persisted onboarding stage instead of resetting to the idle greeting.
 * @param onShowMessage host snackbar callback. 담기 no longer uses it (the Figma 정본 keeps the
 *   conversation open after 저장 — an in-conversation confirmation, not a snackbar-then-dismiss, #100);
 *   it now carries the **report result** notice ([ChatContract.SideEffect.ReportDone], #91) without
 *   dismissing the sheet.
 * @param onDismiss host callback to close the sheet. Chat normally never triggers it from within
 *   (저장 continues the conversation, #100; there is no close button, #117) — the app wires it to the
 *   sheet's swipe/scrim `onDismissRequest`. The **single explicit exception** (#131): the onboarding
 *   [홈으로 가기] CTA emits [ChatContract.SideEffect.NavigateHome], which this sheet routes here.
 */
@Composable
fun ChatSheet(
    itemId: String?,
    onboarding: Boolean = false,
    onShowMessage: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val viewModel: ChatViewModel = hiltViewModel()
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    // Enter fires once per sheet open. The overlay VM is Activity-scoped and persists across
    // open/close (Chat is an app-owned sheet, not a NavDisplay entry), so this guard — not a VM
    // field — is what makes "reset per open" correct: rememberSaveable survives a config change
    // (conversation preserved) but leaves the composition on dismiss, so re-opening re-fires Enter
    // and onEnter() resets state fresh. This kills BUG-1 (re-shown committed cards → duplicate
    // commit) and BUG-2 (stale context on 2nd+ entry).
    var initialized by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (!initialized) {
            initialized = true
            viewModel.handleIntent(ChatContract.Intent.Enter(itemId, onboarding))
        }
    }
    LaunchedEffect(viewModel) {
        viewModel.sideEffect.collect { effect ->
            when (effect) {
                // Snackbar cases — the sheet stays open: 담기 is state-driven (저장=대화 지속, #100)
                // and there is no dismiss from within (#117).
                //  - ReportDone (#91): the report result; the modal already closed via state.
                //  - ShowMessage (#120): an AI call failed; the conversation stays open so the user retries.
                is ChatContract.SideEffect.ReportDone -> onShowMessage(effect.message)
                is ChatContract.SideEffect.ShowMessage -> onShowMessage(effect.message)
                // 온보딩 완주 [홈으로 가기] (#131) — the one explicit dismiss exception (#117 계약의
                // 온보딩 전용 예외): route to the host's close callback.
                ChatContract.SideEffect.NavigateHome -> onDismiss()
            }
        }
    }

    ChatScreen(
        state = state,
        onIntent = viewModel::handleIntent,
    )
}
