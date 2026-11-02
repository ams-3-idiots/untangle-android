package com.untangle.feature.settings

import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.untangle.core.ui.component.areNotificationsEnabled
import com.untangle.feature.settings.presentation.notification.NotificationSettingsContract
import com.untangle.feature.settings.presentation.notification.NotificationSettingsScreen
import com.untangle.feature.settings.presentation.notification.NotificationSettingsViewModel

@Composable
fun NotificationSettingsRoute(
    onBack: () -> Unit,
) {
    val viewModel: NotificationSettingsViewModel = hiltViewModel()
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current

    // 시스템 설정에서 권한을 바꾸고 돌아오는 경로가 있어 화면이 보일 때마다 다시 읽는다.
    LifecycleResumeEffect(viewModel) {
        viewModel.handleIntent(
            NotificationSettingsContract.Intent.PermissionRefreshed(
                granted = context.areNotificationsEnabled(),
                isRuntimePermissionRequired = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU,
            ),
        )
        onPauseOrDispose {}
    }

    LaunchedEffect(viewModel) {
        viewModel.sideEffect.collect { effect ->
            when (effect) {
                NotificationSettingsContract.SideEffect.NavigateBack -> onBack()
            }
        }
    }

    NotificationSettingsScreen(
        state = state,
        onIntent = viewModel::handleIntent,
    )
}
