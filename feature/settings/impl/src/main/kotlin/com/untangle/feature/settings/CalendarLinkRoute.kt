package com.untangle.feature.settings

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.untangle.core.ui.component.resolve
import com.untangle.feature.settings.presentation.calendar.CalendarLinkContract
import com.untangle.feature.settings.presentation.calendar.CalendarLinkScreen
import com.untangle.feature.settings.presentation.calendar.CalendarLinkViewModel
import kotlinx.coroutines.launch

private val CALENDAR_PERMISSIONS = arrayOf(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR)

@Composable
fun CalendarLinkRoute(
    onClose: () -> Unit,
    onShowSnackbar: suspend (String, String?) -> Boolean,
    onCalendarPermissionGranted: () -> Unit,
) {
    val context = LocalContext.current
    val viewModel: CalendarLinkViewModel = hiltViewModel()
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { result ->
        val granted = result.isNotEmpty() && result.values.all { it }
        viewModel.handleIntent(CalendarLinkContract.Intent.PermissionResult(granted))
        if (granted) onCalendarPermissionGranted()
    }

    // 시스템 설정에서 권한을 바꾸고 돌아오는 경로가 있어 화면이 보일 때마다 다시 읽는다.
    LifecycleResumeEffect(viewModel) {
        val granted = context.hasCalendarPermission()
        val returnedFromSettings = viewModel.uiState.value.isAwaitingSettingsReturn
        viewModel.handleIntent(CalendarLinkContract.Intent.Resumed(granted))
        if (granted && returnedFromSettings) onCalendarPermissionGranted()
        onPauseOrDispose {}
    }

    LaunchedEffect(viewModel) {
        viewModel.sideEffect.collect { effect ->
            when (effect) {
                CalendarLinkContract.SideEffect.RequestPermission -> permissionLauncher.launch(CALENDAR_PERMISSIONS)
                CalendarLinkContract.SideEffect.OpenAppSettings -> context.startActivity(
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)),
                )
                CalendarLinkContract.SideEffect.Close -> onClose()
                // 스낵바가 닫힐 때까지 다음 효과(닫기)를 붙잡지 않도록 따로 띄운다.
                is CalendarLinkContract.SideEffect.ShowMessage -> launch {
                    onShowSnackbar(effect.message.resolve(context), null)
                }
            }
        }
    }

    CalendarLinkScreen(
        state = state,
        onIntent = viewModel::handleIntent,
        hasPermission = { context.hasCalendarPermission() },
        isOnline = { context.getSystemService(ConnectivityManager::class.java)?.activeNetwork != null },
    )
}

private fun Context.hasCalendarPermission(): Boolean = CALENDAR_PERMISSIONS.all {
    ContextCompat.checkSelfPermission(this, it) == PackageManager.PERMISSION_GRANTED
}
