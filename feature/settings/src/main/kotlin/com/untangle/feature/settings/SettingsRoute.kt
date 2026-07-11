package com.untangle.feature.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import com.untangle.feature.settings.presentation.SettingsContract
import com.untangle.feature.settings.presentation.SettingsScreen
import com.untangle.feature.settings.presentation.SettingsViewModel
import com.untangle.core.navigation.SettingsRoute as SettingsNavKey

/**
 * Public entry point for the settings feature — the only public composable surface (vertical
 * slice; everything else is `internal`).
 *
 * Stateful: obtains the [SettingsViewModel] via Hilt, subscribes to `uiState`, collects one-shot
 * `sideEffect`s, and renders the stateless [SettingsScreen]. Back navigation is hoisted through
 * [onBack] (the app passes `navigator::goBack`); user notices (feedback submit result) go through
 * [onShowSnackbar], the app-owned Scaffold host (NIA shape, same as feature:todo).
 *
 * @param onBack pop this destination.
 * @param onShowSnackbar suspending host callback `(message, actionLabel?) -> actionPerformed`;
 *   returns `true` when the optional action was tapped (unused here — passed `null` action).
 */
@Composable
fun SettingsRoute(
    onBack: () -> Unit,
    onShowSnackbar: suspend (String, String?) -> Boolean,
) {
    val viewModel: SettingsViewModel = hiltViewModel()
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    LaunchedEffect(viewModel) {
        viewModel.sideEffect.collect { effect ->
            when (effect) {
                is SettingsContract.SideEffect.NavigateBack -> onBack()
                is SettingsContract.SideEffect.ShowMessage ->
                    onShowSnackbar(effect.message, null)
            }
        }
    }

    SettingsScreen(
        state = state,
        onIntent = viewModel::handleIntent,
    )
}

/**
 * Registers the settings destination in the app's Nav3 entry provider. A plain full-screen
 * back-stack destination (navigation-conventions §A "shape 1") — the app threads its shared
 * back/snackbar hosts through [onBack] / [onShowSnackbar].
 */
fun EntryProviderScope<NavKey>.settingsEntry(
    onBack: () -> Unit,
    onShowSnackbar: suspend (String, String?) -> Boolean,
) {
    entry<SettingsNavKey> {
        SettingsRoute(onBack = onBack, onShowSnackbar = onShowSnackbar)
    }
}
