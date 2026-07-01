package com.untangle.feature.inbox

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import com.untangle.feature.inbox.presentation.InboxScreen
import com.untangle.feature.inbox.presentation.InboxSideEffect
import com.untangle.feature.inbox.presentation.InboxViewModel
import com.untangle.core.navigation.InboxRoute as InboxNavKey

/**
 * Public entry point for the inbox feature — the only public composable surface.
 *
 * Stateful: obtains the [InboxViewModel] via Hilt, subscribes to `uiState`, collects
 * one-shot `sideEffect`s, and renders the stateless [InboxScreen]. Navigation is
 * hoisted: destination keys are emitted through [onNavigate]; this feature owns no
 * back stack and never references another feature.
 */
@Composable
fun InboxRoute(
    onNavigate: (NavKey) -> Unit,
) {
    val viewModel: InboxViewModel = hiltViewModel()
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    LaunchedEffect(viewModel) {
        viewModel.sideEffect.collect { effect ->
            when (effect) {
                is InboxSideEffect.Navigate -> onNavigate(effect.key)
            }
        }
    }

    InboxScreen(
        state = state,
        onIntent = viewModel::handleIntent,
    )
}

/**
 * Registers the inbox destination in the app's Nav3 entry provider. The app
 * aggregates each feature's `*Entry` helper inside its `entryProvider { }`.
 */
fun EntryProviderScope<NavKey>.inboxEntry(onNavigate: (NavKey) -> Unit) {
    entry<InboxNavKey> {
        InboxRoute(onNavigate = onNavigate)
    }
}
