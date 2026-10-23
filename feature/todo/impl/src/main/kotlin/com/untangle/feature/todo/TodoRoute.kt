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
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.untangle.core.navigation.request.newRequestId
import com.untangle.core.ui.component.labelRes
import com.untangle.core.ui.component.resolve
import com.untangle.feature.chat.api.ChatRequest
import com.untangle.feature.todo.presentation.contract.TodoContract
import com.untangle.feature.todo.presentation.contract.state.TodoHomeUiState
import com.untangle.feature.todo.presentation.TodoScreen
import com.untangle.feature.todo.presentation.TodoViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.time.DayOfWeek

@Composable
fun TodoRoute(
    onNavigateToNotice: () -> Unit,
    onNavigateToSettings: () -> Unit,
    onNavigateToChat: (ChatRequest) -> Unit,
    onNavigateToTimer: (taskId: String) -> Unit,
    onShowSnackbar: suspend (String, String?) -> Boolean,
    homeUncovered: Boolean,
    onSelectionModeChange: (Boolean) -> Unit,
) {
    val activity = checkNotNull(LocalActivity.current as? ComponentActivity)
    val viewModel: TodoViewModel = hiltViewModel()
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val undoLabel = stringResource(R.string.todo_snackbar_undo)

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

    // 진입마다 여기서 보낸다 — ViewModel은 백스택 엔트리와 함께 살아남아 init으로는 재진입을 못 본다.
    LaunchedEffect(Unit) {
        viewModel.handleIntent(TodoContract.Intent.Enter)
    }

    // 홈 상태를 키에 함께 넣는 이유: 진입 직후엔 로딩이라 한 번은 그냥 흘러가고, 첫 Room 방출로
    // "할 일 0개"가 확정된 순간 다시 물어야 한다.
    // 실행 취소 스낵바가 닫히면(undoActionId가 비면) 같은 조건을 다시 본다 — 스낵바가 떠 있는 동안은 ViewModel이 열지 않는다.
    LaunchedEffect(
        homeUncovered,
        state.home is TodoHomeUiState.Loading,
        state.home is TodoHomeUiState.Empty,
        state.undoActionId == null,
    ) {
        if (homeUncovered) viewModel.handleIntent(TodoContract.Intent.ConsiderAutoOpenChat)
    }

    // 챗 브레인덤프로 저장된 할 일도 대상이라, 채팅 탭에서 돌아와 홈이 드러나는 순간 다시 판정한다
    // (홈에서 직접 추가한 경우는 ViewModel이 삽입 직후에 이미 물었다).
    LaunchedEffect(homeUncovered, state.home is TodoHomeUiState.Loading) {
        if (homeUncovered && state.home !is TodoHomeUiState.Loading) {
            viewModel.handleIntent(TodoContract.Intent.CheckFeedbackDue)
        }
    }

    LaunchedEffect(viewModel) {
        var undoJob: Job? = null
        viewModel.sideEffect.collect { effect ->
            when (effect) {
                TodoContract.SideEffect.NavigateToNotice -> onNavigateToNotice()
                TodoContract.SideEffect.NavigateToSettings -> onNavigateToSettings()
                is TodoContract.SideEffect.NavigateToChat -> onNavigateToChat(effect.toRequest(newRequestId()))
                is TodoContract.SideEffect.NavigateToTimer -> onNavigateToTimer(effect.taskId)
                TodoContract.SideEffect.RequestNotificationPermission ->
                    permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                // 안내가 커밋 결과라 시트가 아니라 홈 위에 뜬다 — ✓와 함께 시트는 이미 닫혔다.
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
    is TodoContract.SideEffect.NavigateToChat.SplitIntro -> ChatRequest.SplitIntro(id, source)
    is TodoContract.SideEffect.NavigateToChat.AttachTasks -> ChatRequest.AttachTasks(taskIds, id, source)
}
