package com.untangle.feature.todo

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import com.untangle.feature.todo.presentation.archive.ArchiveContract
import com.untangle.feature.todo.presentation.archive.ArchiveScreen
import com.untangle.feature.todo.presentation.archive.ArchiveViewModel
import com.untangle.core.navigation.ArchiveRoute as ArchiveNavKey

/**
 * Public entry point for the 보관함 (archive) page (#99) — a back-stack destination reached from the
 * home header's hamburger menu.
 *
 * Stateful: obtains the [ArchiveViewModel] via Hilt, subscribes to `uiState`, collects one-shot
 * `sideEffect`s, and renders the stateless [ArchiveScreen]. Navigation (back → home) is hoisted
 * through [onNavigate]; this feature owns no back stack and never references another feature.
 * Restore confirmations are hoisted through [onShowSnackbar] (the app owns the single SnackbarHost).
 */
@Composable
fun ArchiveRoute(
    onNavigate: (NavKey) -> Unit,
    onShowSnackbar: suspend (String, String?) -> Boolean,
) {
    val viewModel: ArchiveViewModel = hiltViewModel()
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    LaunchedEffect(viewModel) {
        viewModel.sideEffect.collect { effect ->
            when (effect) {
                is ArchiveContract.SideEffect.Navigate -> onNavigate(effect.key)
                is ArchiveContract.SideEffect.ShowMessage -> onShowSnackbar(effect.message, null)
            }
        }
    }

    ArchiveScreen(
        state = state,
        onIntent = viewModel::handleIntent,
    )
}

/**
 * Registers the archive destination in the app's Nav3 entry provider. The app threads its shared
 * snackbar host through [onShowSnackbar] so this back-stack destination can surface the restore
 * confirmation on the app-level Scaffold host.
 */
fun EntryProviderScope<NavKey>.archiveEntry(
    onNavigate: (NavKey) -> Unit,
    onShowSnackbar: suspend (String, String?) -> Boolean,
) {
    entry<ArchiveNavKey> {
        ArchiveRoute(onNavigate = onNavigate, onShowSnackbar = onShowSnackbar)
    }
}
