package com.untangle.feature.todo

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
 * [TEA-256] 예시/데모: a minimal [SnackbarHost] overlays the stateless screen to consume
 * the one-shot [TodoContract.SideEffect.ShowMessage] (remote-sync failure notice) —
 * [TodoScreen] itself stays stateless and Scaffold-free.
 */
@Composable
fun TodoRoute(
    onNavigate: (NavKey) -> Unit,
) {
    val viewModel: TodoViewModel = hiltViewModel()
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(viewModel) {
        viewModel.sideEffect.collect { effect ->
            when (effect) {
                is TodoContract.SideEffect.Navigate -> onNavigate(effect.key)
                is TodoContract.SideEffect.ShowMessage ->
                    snackbarHostState.showSnackbar(effect.message)
            }
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        TodoScreen(
            state = state,
            onIntent = viewModel::handleIntent,
        )
        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding(),
        )
    }
}

/**
 * Registers the todo destination in the app's Nav3 entry provider.
 */
fun EntryProviderScope<NavKey>.todoEntry(onNavigate: (NavKey) -> Unit) {
    entry<TodoNavKey> {
        TodoRoute(onNavigate = onNavigate)
    }
}
