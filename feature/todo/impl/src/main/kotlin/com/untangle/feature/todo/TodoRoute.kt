package com.untangle.feature.todo

import android.content.Context
import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.withResumed
import com.google.android.play.core.review.ReviewManagerFactory
import com.untangle.core.common.result.runCatchingCancellable
import com.untangle.core.navigation.request.newRequestId
import com.untangle.core.ui.component.NotificationPermissionDialog
import com.untangle.core.ui.component.areNotificationsEnabled
import com.untangle.core.ui.component.labelRes
import com.untangle.core.ui.component.resolve
import com.untangle.feature.chat.api.ChatRequest
import com.untangle.feature.todo.api.TodoRequest
import com.untangle.feature.todo.presentation.contract.TodoContract
import com.untangle.feature.todo.presentation.contract.state.TodoInboxUiState
import com.untangle.feature.todo.presentation.TodoScreen
import com.untangle.feature.todo.presentation.TodoViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import java.time.DayOfWeek

@Composable
fun TodoRoute(
    onNavigateToNotice: () -> Unit,
    onNavigateToSettings: () -> Unit,
    onNavigateToChat: (ChatRequest) -> Unit,
    onNavigateToTimer: (taskId: String) -> Unit,
    onShowSnackbar: suspend (String, String?) -> Boolean,
    onSelectionModeChange: (Boolean) -> Unit,
    request: TodoRequest?,
) {
    val activity = checkNotNull(LocalActivity.current as? ComponentActivity)
    val viewModel: TodoViewModel = hiltViewModel()
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val undoLabel = stringResource(R.string.todo_snackbar_undo)
    var permissionDialogOpen by remember { mutableStateOf(false) }

    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        viewModel.handleIntent(TodoContract.Intent.NotificationPermissionResult(granted))
    }

    LaunchedEffect(viewModel) {
        viewModel.handleIntent(TodoContract.Intent.CheckNotificationPermission(notificationPermission(context)))
    }
    LifecycleResumeEffect(viewModel) {
        viewModel.handleIntent(TodoContract.Intent.NotificationPermissionChanged(notificationPermission(context)))
        onPauseOrDispose { }
    }

    // uiState를 직접 수집한다 — 재구성 뒤에 알리면 동작 막대가 나타나는 프레임과 하단 바가 사라지는 프레임이 어긋난다.
    // 떠날 때 false로 되돌려야 재진입 첫 프레임에 남은 true가 하단 바를 숨기지 않는다.
    val currentOnSelectionModeChange by rememberUpdatedState(onSelectionModeChange)
    LaunchedEffect(viewModel) {
        viewModel.uiState
            .map { it.selectedIds != null }
            .distinctUntilChanged()
            .collect { currentOnSelectionModeChange(it) }
    }
    DisposableEffect(Unit) { onDispose { currentOnSelectionModeChange(false) } }

    // 할 일 탭은 다른 화면·탭에 가려지면(전환이 끝나면) dispose되고, 백그라운드에서는 dispose되지 않는다.
    // 다른 Feature가 할 일 탭에 정리를 알리지 않으므로 떠날 때 스스로 시트를 닫는다. 회전은 시트와 초안을 남긴다.
    DisposableEffect(viewModel) {
        onDispose {
            if (!activity.isChangingConfigurations) {
                viewModel.handleIntent(TodoContract.Intent.DismissSheets)
            }
        }
    }

    LaunchedEffect(request?.id) { request?.let(viewModel::onExternalRequest) }

    // 진입마다 여기서 보낸다 — ViewModel은 백스택 엔트리와 함께 살아남아 init으로는 재진입을 못 본다.
    LaunchedEffect(Unit) {
        viewModel.handleIntent(TodoContract.Intent.Enter)
    }

    // 챗 브레인덤프로 저장된 할 일도 대상이라, 채팅 탭에서 돌아와 할 일 탭이 다시 그려질 때 판정한다. 전환·예측 뒤로 가기
    // 중에는 뒤에 깔린 할 일 탭도 컴포즈되므로, 전환이 끝나 RESUMED가 된 뒤에 묻는다.
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(viewModel, state.inbox is TodoInboxUiState.Loading) {
        if (state.inbox is TodoInboxUiState.Loading) return@LaunchedEffect
        lifecycle.withResumed { viewModel.handleIntent(TodoContract.Intent.CheckFeedbackDue) }
    }

    LaunchedEffect(viewModel) {
        var undoJob: Job? = null
        viewModel.sideEffect.collect { effect ->
            when (effect) {
                TodoContract.SideEffect.NavigateToNotice -> onNavigateToNotice()
                TodoContract.SideEffect.NavigateToSettings -> onNavigateToSettings()
                is TodoContract.SideEffect.NavigateToChat -> onNavigateToChat(effect.toRequest(newRequestId()))
                is TodoContract.SideEffect.NavigateToTimer -> onNavigateToTimer(effect.taskId)
                // 런타임 권한이 없는 OS는 앱 알림 차단만 설정 화면으로 안내한다.
                TodoContract.SideEffect.RequestNotificationPermission -> when {
                    Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU ->
                        permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    !context.areNotificationsEnabled() -> permissionDialogOpen = true
                }
                // 할당량·Play 부재로 창이 안 떠도 결과는 같다(API가 알려 주지 않는다) — 실패는 삼킨다.
                TodoContract.SideEffect.RequestInAppReview -> launch {
                    runCatchingCancellable {
                        val manager = ReviewManagerFactory.create(activity)
                        val info = manager.requestReviewFlow().await()
                        // Play 응답을 기다리는 사이 열린 시트 위로 겹쳐 띄우지 않는다.
                        if (viewModel.uiState.value.isFeedbackSurfaceIdle) manager.launchReviewFlow(activity, info).await()
                    }
                }
                // 안내가 커밋 결과라 시트가 아니라 Inbox 위에 뜬다 — ✓와 함께 시트는 이미 닫혔다.
                // 띄우는 동안 수집이 막히지 않게 자식으로 띄운다.
                is TodoContract.SideEffect.ShowMessage ->
                    launch { onShowSnackbar(effect.message.resolve(context), null) }
                // 호스트가 스낵바를 줄 세우므로 앞 undoJob을 취소해 닫아야 새 안내가 바로 뜬다. 취소돼도 finally가
                // 닫힘을 ViewModel에 알린다.
                is TodoContract.SideEffect.ShowUndo -> {
                    undoJob?.cancel()
                    val text = effect.message.resolve(context)
                    undoJob = launch {
                        var undone = false
                        try {
                            undone = onShowSnackbar(text, undoLabel)
                        } finally {
                            viewModel.handleIntent(
                                if (undone) {
                                    TodoContract.Intent.Undo(effect.actionId)
                                } else {
                                    TodoContract.Intent.UndoClosed(effect.actionId)
                                },
                            )
                        }
                    }
                }
                // 취소돼도 finally가 UndoClosed를 보내지만 undoActionId가 이미 비어 무시된다.
                TodoContract.SideEffect.DismissUndo -> undoJob?.cancel()
            }
        }
    }

    TodoScreen(
        state = state,
        onIntent = viewModel::handleIntent,
    )

    if (permissionDialogOpen) {
        NotificationPermissionDialog(onDismissRequest = { permissionDialogOpen = false })
    }
}

private fun notificationPermission(context: Context): Boolean? =
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
        null
    } else {
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
    }

private fun TodoContract.UndoMessage.resolve(context: Context): String = when (this) {
    is TodoContract.UndoMessage.Deleted ->
        if (count > 1) {
            context.getString(R.string.todo_snackbar_deleted_count, count)
        } else {
            context.getString(R.string.todo_snackbar_deleted)
        }
    is TodoContract.UndoMessage.Moved -> {
        val moved = if (count > 1) {
            // 날짜가 늘 '일'로 끝나 "로"가 붙는다.
            context.getString(R.string.todo_snackbar_moved_count, count, day.monthValue, day.dayOfMonth)
        } else {
            // 받침이 ㄹ이 아닌 요일(목·금) 뒤에는 "으로", 나머지(ㄹ 받침인 월·일 포함)는 "로"가 붙는다.
            val movedRes = when (day.dayOfWeek) {
                DayOfWeek.THURSDAY, DayOfWeek.FRIDAY -> R.string.todo_snackbar_moved_euro
                else -> R.string.todo_snackbar_moved_ro
            }
            context.getString(movedRes, day.monthValue, day.dayOfMonth, context.getString(day.dayOfWeek.labelRes()))
        }
        if (isReminderRejected) context.getString(R.string.todo_snackbar_moved_reminder_skipped, moved) else moved
    }
}

private fun TodoContract.SideEffect.NavigateToChat.toRequest(id: String): ChatRequest = when (this) {
    is TodoContract.SideEffect.NavigateToChat.Open -> ChatRequest.Open(id, source)
    is TodoContract.SideEffect.NavigateToChat.SplitTask -> ChatRequest.SplitTask(taskId, id, source)
    is TodoContract.SideEffect.NavigateToChat.AttachTasks -> ChatRequest.AttachTasks(taskIds, id, source)
}
