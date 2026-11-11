package com.untangle.feature.settings

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.app.ActivityCompat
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

/** 연동 안내, 권한 요청, 캘린더 고르기를 한 화면에서 차례로 보인다. [onClose]로 나가면 연동은 그대로다. */
@Composable
fun CalendarLinkRoute(
    changeCalendar: Boolean,
    onClose: () -> Unit,
    onShowSnackbar: suspend (String, String?) -> Boolean,
) {
    val activity = checkNotNull(LocalActivity.current)
    val context = LocalContext.current
    val viewModel: CalendarLinkViewModel = hiltViewModel()
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { result ->
        viewModel.handleIntent(
            CalendarLinkContract.Intent.PermissionResult(
                granted = result.isNotEmpty() && result.values.all { it },
                // 거절 뒤 근거를 보일 수 없으면 다음 요청은 창 없이 거절로 돌아온다.
                canAskAgain = CALENDAR_PERMISSIONS.any { ActivityCompat.shouldShowRequestPermissionRationale(activity, it) },
            ),
        )
    }

    LaunchedEffect(viewModel) {
        viewModel.handleIntent(CalendarLinkContract.Intent.Start(changeCalendar))
    }

    // 시스템 설정에서 권한을 바꾸고 돌아오는 경로가 있어 화면이 보일 때마다 다시 읽는다.
    LifecycleResumeEffect(viewModel) {
        viewModel.handleIntent(CalendarLinkContract.Intent.Resumed(context.hasCalendarPermission()))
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
    )
}

private fun Context.hasCalendarPermission(): Boolean = CALENDAR_PERMISSIONS.all {
    ContextCompat.checkSelfPermission(this, it) == PackageManager.PERMISSION_GRANTED
}
