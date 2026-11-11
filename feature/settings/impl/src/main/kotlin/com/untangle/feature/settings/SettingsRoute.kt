package com.untangle.feature.settings

import android.net.ConnectivityManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.untangle.core.ui.component.resolve
import com.untangle.feature.settings.presentation.SettingsContract
import com.untangle.feature.settings.presentation.SettingsScreen
import com.untangle.feature.settings.presentation.SettingsViewModel

/** [onShowSnackbar]: `(message, actionLabel?) -> actionPerformed`. */
@Composable
fun SettingsRoute(
    onBack: () -> Unit,
    onNavigateToNotificationSettings: () -> Unit,
    onNavigateToPrivacy: () -> Unit,
    onNavigateToCalendarLink: (changeCalendar: Boolean) -> Unit,
    onShowSnackbar: suspend (String, String?) -> Boolean,
) {
    val viewModel: SettingsViewModel = hiltViewModel()
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    val context = LocalContext.current

    LaunchedEffect(viewModel) {
        viewModel.sideEffect.collect { effect ->
            when (effect) {
                is SettingsContract.SideEffect.NavigateBack -> onBack()
                SettingsContract.SideEffect.NavigateToNotificationSettings -> onNavigateToNotificationSettings()
                SettingsContract.SideEffect.NavigateToPrivacy -> onNavigateToPrivacy()
                is SettingsContract.SideEffect.NavigateToCalendarLink -> onNavigateToCalendarLink(effect.changeCalendar)
                is SettingsContract.SideEffect.ShowMessage ->
                    onShowSnackbar(effect.message.resolve(context), null)
            }
        }
    }

    SettingsScreen(
        state = state,
        onIntent = viewModel::handleIntent,
        isOnline = { context.getSystemService(ConnectivityManager::class.java)?.activeNetwork != null },
    )
}
