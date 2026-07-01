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
 */
@Composable
fun TodoRoute(
    onNavigate: (NavKey) -> Unit,
) {
    val viewModel: TodoViewModel = hiltViewModel()
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    LaunchedEffect(viewModel) {
        viewModel.sideEffect.collect { effect ->
            when (effect) {
                is TodoContract.SideEffect.Navigate -> onNavigate(effect.key)
            }
        }
    }

    TodoScreen(
        state = state,
        onIntent = viewModel::handleIntent,
    )
}

/**
 * Registers the todo destination in the app's Nav3 entry provider.
 */
fun EntryProviderScope<NavKey>.todoEntry(onNavigate: (NavKey) -> Unit) {
    entry<TodoNavKey> {
        TodoRoute(onNavigate = onNavigate)
    }
}
