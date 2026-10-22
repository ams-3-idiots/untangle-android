package com.untangle.feature.chat

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.untangle.core.ui.component.resolve
import com.untangle.feature.chat.api.ChatRequest
import com.untangle.feature.chat.presentation.ChatScreen
import com.untangle.feature.chat.presentation.ChatViewModel
import com.untangle.feature.chat.presentation.contract.ChatContract
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

@Composable
fun ChatRoute(
    request: ChatRequest?,
    onNavigateToPlanDay: (date: String) -> Unit,
    onNavigateToTodo: () -> Unit,
    onShowSnackbar: suspend (String, String?) -> Boolean,
) {
    val viewModel: ChatViewModel = hiltViewModel()
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val activity = LocalActivity.current
    val snackbarScope = rememberCoroutineScope()
    var snackbarJob by remember { mutableStateOf<Job?>(null) }
    // 호스트는 스낵바를 줄 세워 하나씩 다 보여 주므로, 새 스낵바가 떠 있는 것을 취소하고 대신 뜬다.
    fun showSnackbar(block: suspend () -> Unit) {
        snackbarJob?.cancel()
        snackbarJob = snackbarScope.launch { block() }
    }
    val inputFocus = remember { FocusRequester() }
    val micPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        viewModel.handleIntent(ChatContract.Intent.MicPermissionResult(granted))
    }

    // NavDisplay는 맨 위 entry만 그리므로 이 화면의 컴포지션 구간이 채팅 탭이 맨 위인 구간이다.
    // 회전은 같은 구간이라 닫힘으로 세지 않는다.
    DisposableEffect(viewModel) {
        onDispose {
            if (activity?.isChangingConfigurations != true) viewModel.onHidden()
        }
    }
    LaunchedEffect(viewModel, request?.id) { viewModel.onShown(request) }

    LifecycleStartEffect(viewModel) {
        onStopOrDispose { viewModel.handleIntent(ChatContract.Intent.CancelVoice) }
    }

    LaunchedEffect(viewModel) {
        viewModel.sideEffect.collect { effect ->
            when (effect) {
                is ChatContract.SideEffect.ReportDone ->
                    showSnackbar { onShowSnackbar(effect.message.resolve(context), null) }
                is ChatContract.SideEffect.ShowMessage ->
                    showSnackbar { onShowSnackbar(effect.message.resolve(context), null) }
                is ChatContract.SideEffect.NavigateToPlanDay -> onNavigateToPlanDay(effect.date)
                ChatContract.SideEffect.NavigateToTodo -> onNavigateToTodo()
                ChatContract.SideEffect.FocusInput -> inputFocus.requestFocus()
                ChatContract.SideEffect.RequestMicPermission -> micPermission.launch(Manifest.permission.RECORD_AUDIO)
                ChatContract.SideEffect.ShowMicPermissionSnackbar -> showSnackbar {
                    val openSettings = onShowSnackbar(
                        context.getString(R.string.chat_voice_permission_denied),
                        context.getString(R.string.chat_voice_permission_action),
                    )
                    if (openSettings) {
                        context.startActivity(
                            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)),
                        )
                    }
                }
            }
        }
    }

    ChatScreen(
        state = state,
        onIntent = viewModel::handleIntent,
        onMicClick = {
            val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
            viewModel.handleIntent(ChatContract.Intent.TapMic(granted))
        },
        inputFocus = inputFocus,
    )
}
