package com.untangle.feature.chat

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.untangle.core.designsystem.component.UntangleSnackbar
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.core.ui.TrackScreenViewEvent
import com.untangle.core.ui.component.resolve
import com.untangle.feature.chat.presentation.ChatScreen
import com.untangle.feature.chat.presentation.ChatViewModel
import com.untangle.feature.chat.presentation.contract.ChatContract
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * 스낵바를 시트가 직접 호스팅한다 — 챗은 자체 window(`ModalBottomSheet`)라 app window의 스낵바는
 * 시트 **뒤에** 그려져 보이지 않는다.
 */
@Composable
internal fun ChatSheet(
    itemId: String?,
    splitIntro: Boolean,
    onDismiss: () -> Unit,
    onOpened: () -> Unit,
    onNavigateToPlanDay: (date: String) -> Unit,
    onNavigateToTodo: () -> Unit,
) {
    val viewModel: ChatViewModel = hiltViewModel()
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val snackbarScope = rememberCoroutineScope()
    var snackbarJob by remember { mutableStateOf<Job?>(null) }
    // 호스트는 스낵바를 줄 세워 하나씩 다 보여 주므로, 새 스낵바가 떠 있는 것을 취소하고 대신 뜬다.
    fun showSnackbar(block: suspend () -> Unit) {
        snackbarJob?.cancel()
        snackbarJob = snackbarScope.launch { block() }
    }
    val context = LocalContext.current
    val micPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        viewModel.handleIntent(ChatContract.Intent.MicPermissionResult(granted))
    }

    // 챗은 NavDisplay entry가 아니라 오버레이 시트라 백스택 기반 화면 조회 계측이 닿지 않는다.
    TrackScreenViewEvent(SCREEN_CHAT)

    DisposableEffect(viewModel) {
        if (viewModel.onSheetShown()) onOpened()
        onDispose {
            if (context.activity()?.isChangingConfigurations != true) viewModel.onSheetClosed()
        }
    }

    // 듣기는 시트가 보이고 앱이 앞에 있는 동안만이다 — 회전도 정리를 건너뛰지 않는다.
    LifecycleStartEffect(viewModel) {
        onStopOrDispose { viewModel.handleIntent(ChatContract.Intent.CancelVoice) }
    }

    // "오픈당 1회 리셋"을 만드는 건 VM 필드가 아니라 이 가드다 — 오버레이 VM은 Activity 스코프라
    // open/close를 넘어 살아남고, 없으면 재담기 중복 저장·재진입 stale 컨텍스트가 생긴다.
    var initialized by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (!initialized) {
            initialized = true
            // 수정 시트 [쪼개기]는 이어가던 대화 위에 `{제목} 쪼개줘` 턴 하나를 얹는다 — 진입 자체는
            // 인자 없는 열기와 같다(복원·진입 조회).
            viewModel.handleIntent(ChatContract.Intent.Enter)
            if (itemId != null) {
                viewModel.handleIntent(ChatContract.Intent.EnterSplitTarget(itemId))
            } else if (splitIntro) {
                viewModel.handleIntent(ChatContract.Intent.EnterSplitIntro)
            }
        }
    }
    // 문구는 값이 실려 오므로 수집 코루틴 안에서 `resolve(context)`로 푼다.
    LaunchedEffect(viewModel) {
        viewModel.sideEffect.collect { effect ->
            when (effect) {
                is ChatContract.SideEffect.ReportDone ->
                    showSnackbar { snackbarHostState.showSnackbar(effect.message.resolve(context)) }
                is ChatContract.SideEffect.ShowMessage ->
                    showSnackbar { snackbarHostState.showSnackbar(effect.message.resolve(context)) }
                is ChatContract.SideEffect.NavigateToPlanDay -> onNavigateToPlanDay(effect.date)
                ChatContract.SideEffect.NavigateToTodo -> onNavigateToTodo()
                ChatContract.SideEffect.RequestMicPermission -> micPermission.launch(Manifest.permission.RECORD_AUDIO)
                ChatContract.SideEffect.MicPermissionDenied -> {
                    showSnackbar {
                        val result = snackbarHostState.showSnackbar(
                            message = context.getString(R.string.chat_voice_permission_denied),
                            actionLabel = context.getString(R.string.chat_voice_permission_action),
                        )
                        if (result == SnackbarResult.ActionPerformed) {
                            // 마이크 권한 화면으로 바로 가는 공개 인텐트가 없다. OS가 아직 권한 창을 다시 띄워 주면 그 창이 더 가깝다.
                            val activity = context.activity()
                            if (activity != null &&
                                ActivityCompat.shouldShowRequestPermissionRationale(activity, Manifest.permission.RECORD_AUDIO)
                            ) {
                                micPermission.launch(Manifest.permission.RECORD_AUDIO)
                            } else {
                                context.startActivity(
                                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)),
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    Box {
        ChatScreen(
            state = state,
            onIntent = viewModel::handleIntent,
            handle = { ChatHandle() },
            onClose = onDismiss,
            onMicClick = {
                val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                    PackageManager.PERMISSION_GRANTED
                viewModel.handleIntent(ChatContract.Intent.TapMic(granted))
            },
        )
        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(horizontal = UntangleTheme.dimens.space4)
                // 입력바(아래 여백 space5 + 높이 space14) 위 space4.
                .padding(
                    bottom = UntangleTheme.dimens.space5 + UntangleTheme.dimens.space14 + UntangleTheme.dimens.space4,
                ),
            snackbar = { UntangleSnackbar(it) },
        )
    }
}

@Composable
private fun ChatHandle() {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = UntangleTheme.dimens.space3),
    ) {
        Box(
            modifier = Modifier
                .size(width = UntangleTheme.dimens.space12, height = HANDLE_HEIGHT)
                .clip(UntangleTheme.shapes.pill)
                .background(UntangleTheme.colors.label.assistive),
        )
    }
}

private val HANDLE_HEIGHT = 6.dp

private const val SCREEN_CHAT = "chat"

private tailrec fun Context.activity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.activity()
    else -> null
}
