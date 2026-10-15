package com.untangle.feature.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import com.untangle.core.ui.component.resolve
import com.untangle.feature.settings.presentation.SettingsContract
import com.untangle.feature.settings.presentation.SettingsScreen
import com.untangle.feature.settings.presentation.SettingsViewModel
import com.untangle.feature.settings.api.SettingsRoute as SettingsNavKey

/** [onShowSnackbar]: `(message, actionLabel?) -> actionPerformed`. */
@Composable
fun SettingsRoute(
    onBack: () -> Unit,
    onNavigate: (NavKey) -> Unit,
    onShowSnackbar: suspend (String, String?) -> Boolean,
) {
    val viewModel: SettingsViewModel = hiltViewModel()
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    val context = LocalContext.current

    LaunchedEffect(viewModel) {
        viewModel.sideEffect.collect { effect ->
            when (effect) {
                is SettingsContract.SideEffect.NavigateBack -> onBack()
                is SettingsContract.SideEffect.Navigate -> onNavigate(effect.key)
                is SettingsContract.SideEffect.ShowMessage ->
                    onShowSnackbar(effect.message.resolve(context), null)
            }
        }
    }

    SettingsScreen(
        state = state,
        onIntent = viewModel::handleIntent,
    )
}

fun EntryProviderScope<NavKey>.settingsEntry(
    onBack: () -> Unit,
    onNavigate: (NavKey) -> Unit,
    onShowSnackbar: suspend (String, String?) -> Boolean,
) {
    entry<SettingsNavKey> {
        SettingsRoute(onBack = onBack, onNavigate = onNavigate, onShowSnackbar = onShowSnackbar)
    }
}
