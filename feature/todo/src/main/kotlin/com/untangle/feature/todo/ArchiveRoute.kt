package com.untangle.feature.todo

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import com.untangle.core.ui.component.resolve
import com.untangle.feature.todo.presentation.archive.ArchiveContract
import com.untangle.feature.todo.presentation.archive.ArchiveScreen
import com.untangle.feature.todo.presentation.archive.ArchiveViewModel
import com.untangle.core.navigation.ArchiveRoute as ArchiveNavKey

@Composable
fun ArchiveRoute(
    onNavigate: (NavKey) -> Unit,
    onShowSnackbar: suspend (String, String?) -> Boolean,
) {
    val viewModel: ArchiveViewModel = hiltViewModel()
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    val context = LocalContext.current

    LaunchedEffect(viewModel) {
        viewModel.sideEffect.collect { effect ->
            when (effect) {
                is ArchiveContract.SideEffect.Navigate -> onNavigate(effect.key)
                is ArchiveContract.SideEffect.ShowMessage ->
                    onShowSnackbar(effect.message.resolve(context), null)
            }
        }
    }

    ArchiveScreen(
        state = state,
        onIntent = viewModel::handleIntent,
    )
}

fun EntryProviderScope<NavKey>.archiveEntry(
    onNavigate: (NavKey) -> Unit,
    onShowSnackbar: suspend (String, String?) -> Boolean,
) {
    entry<ArchiveNavKey> {
        ArchiveRoute(onNavigate = onNavigate, onShowSnackbar = onShowSnackbar)
    }
}
