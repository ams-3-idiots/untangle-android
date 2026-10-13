package com.untangle.feature.settings

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import com.untangle.feature.settings.presentation.notification.NotificationSettingsContract
import com.untangle.feature.settings.presentation.notification.NotificationSettingsScreen
import com.untangle.feature.settings.presentation.notification.NotificationSettingsViewModel
import com.untangle.core.navigation.key.NotificationSettingsRoute as NotificationSettingsNavKey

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
                granted = context.hasNotificationPermission(),
                isRuntimePermissionRequired = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU,
            ),
        )
        onPauseOrDispose {}
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        viewModel.handleIntent(NotificationSettingsContract.Intent.PermissionRequestResult(granted))
    }

    LaunchedEffect(viewModel) {
        viewModel.sideEffect.collect { effect ->
            when (effect) {
                NotificationSettingsContract.SideEffect.NavigateBack -> onBack()

                NotificationSettingsContract.SideEffect.RequestPermission ->
                    permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)

                NotificationSettingsContract.SideEffect.OpenSystemNotificationSettings ->
                    // 알림 설정 화면이 없는 기기가 있다 — 안내를 못 여는 것이 크래시보다 낫다.
                    runCatching { context.startActivity(appNotificationSettingsIntent(context)) }
            }
        }
    }

    NotificationSettingsScreen(
        state = state,
        onIntent = viewModel::handleIntent,
    )
}

fun EntryProviderScope<NavKey>.notificationSettingsEntry(
    onBack: () -> Unit,
) {
    entry<NotificationSettingsNavKey> {
        NotificationSettingsRoute(onBack = onBack)
    }
}

/** Android 12 이하에는 런타임 알림 권한이 없어 늘 허용이다(minSdk 28). */
private fun Context.hasNotificationPermission(): Boolean =
    Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
        checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

private fun appNotificationSettingsIntent(context: Context): Intent =
    Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
        .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
