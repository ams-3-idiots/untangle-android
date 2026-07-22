package com.untangle.feature.todo

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import com.untangle.feature.todo.presentation.TodoContract
import com.untangle.feature.todo.presentation.TodoScreen
import com.untangle.feature.todo.presentation.TodoViewModel
import com.untangle.core.navigation.TodoRoute as TodoNavKey

/**
 * Public entry point for the todo feature — the only public composable surface.
 *
 * Stateful: obtains the [TodoViewModel] via Hilt, subscribes to `uiState`, collects
 * one-shot `sideEffect`s, and renders the stateless [TodoScreen]. Navigation is hoisted
 * through [onNavigate]; this feature owns no back stack and never references another
 * feature.
 *
 * User-facing messages are hoisted through [onShowSnackbar] — the app owns the single
 * [androidx.compose.material3.SnackbarHostState] on its Scaffold (NIA shape); this feature only maps
 * the one-shot notices ([TodoContract.SideEffect.ShowMessage] /
 * [TodoContract.SideEffect.ShowUndoMessage]) onto the callback and stays Scaffold-free.
 *
 * @param onShowSnackbar suspending host callback `(message, actionLabel?) -> actionPerformed`;
 * returns `true` when the optional action was tapped. Both parts are used: plain notices pass a
 * `null` action, while [TodoContract.SideEffect.ShowUndoMessage] passes "실행취소" and, on a `true`
 * return, fires the effect's `undo` intent back into the ViewModel (#138).
 */
@Composable
fun TodoRoute(
    onNavigate: (NavKey) -> Unit,
    onShowSnackbar: suspend (String, String?) -> Boolean,
) {
    val viewModel: TodoViewModel = hiltViewModel()
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    LaunchedEffect(viewModel) {
        viewModel.sideEffect.collect { effect ->
            when (effect) {
                is TodoContract.SideEffect.Navigate -> onNavigate(effect.key)
                is TodoContract.SideEffect.ShowMessage ->
                    onShowSnackbar(effect.message, null)
                // 실행취소 (#138): the effect carries its own reverse intent — show it with the
                // action label and, when tapped, send that intent straight back.
                is TodoContract.SideEffect.ShowUndoMessage ->
                    if (onShowSnackbar(effect.message, "실행취소")) viewModel.handleIntent(effect.undo)
            }
        }
    }

    TodoScreen(
        state = state,
        onIntent = viewModel::handleIntent,
    )
}

/**
 * Registers the todo destination in the app's Nav3 entry provider. The app threads its
 * shared snackbar host through [onShowSnackbar] so this back-stack destination can surface
 * messages on the app-level Scaffold host.
 */
fun EntryProviderScope<NavKey>.todoEntry(
    onNavigate: (NavKey) -> Unit,
    onShowSnackbar: suspend (String, String?) -> Boolean,
) {
    entry<TodoNavKey> {
        TodoRoute(onNavigate = onNavigate, onShowSnackbar = onShowSnackbar)
    }
}
