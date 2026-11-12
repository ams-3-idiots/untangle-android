package com.untangle.feature.plan

import android.content.ActivityNotFoundException
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.provider.CalendarContract
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.untangle.core.navigation.request.newRequestId
import com.untangle.core.ui.component.clockLabel
import com.untangle.core.ui.component.labelRes
import com.untangle.core.ui.component.resolve
import com.untangle.feature.chat.api.ChatRequest
import com.untangle.feature.plan.api.PlanRequest
import com.untangle.feature.plan.presentation.PlanScreen
import com.untangle.feature.plan.presentation.PlanViewModel
import com.untangle.feature.plan.presentation.component.BlockDragState
import com.untangle.feature.plan.presentation.contract.PlanContract
import java.time.DayOfWeek
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlin.math.abs

@Composable
fun PlanRoute(
    onNavigateToNotice: () -> Unit,
    onNavigateToSettings: () -> Unit,
    onNavigateToChat: (ChatRequest) -> Unit,
    onNavigateToTimer: (taskId: String) -> Unit,
    onShowSnackbar: suspend (String, String?) -> Boolean,
    onSelectionModeChange: (Boolean) -> Unit,
    request: PlanRequest?,
) {
    val activity = checkNotNull(LocalActivity.current as? ComponentActivity)
    val viewModel = hiltViewModel<PlanViewModel>()
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val undoLabel = stringResource(R.string.plan_snackbar_undo)
    val undoFailedText = stringResource(R.string.plan_snackbar_undo_failed)
    val eventOpenFailedText = stringResource(R.string.plan_event_open_failed)

    LifecycleResumeEffect(viewModel) {
        viewModel.handleIntent(PlanContract.Intent.Resumed)
        onPauseOrDispose { viewModel.handleIntent(PlanContract.Intent.Paused) }
    }

    val drag = remember { BlockDragState() }

    // uiState를 직접 수집해 동작 막대와 하단 바가 같은 프레임에 바뀐다.
    val currentOnSelectionModeChange by rememberUpdatedState(onSelectionModeChange)
    LaunchedEffect(viewModel) {
        viewModel.uiState
            .map { it.selectedIds != null }
            .distinctUntilChanged()
            .collect { currentOnSelectionModeChange(it) }
    }
    DisposableEffect(Unit) { onDispose { currentOnSelectionModeChange(false) } }

    // ViewModel은 탭을 떠나도 살아남는다.
    DisposableEffect(viewModel) {
        onDispose {
            if (!activity.isChangingConfigurations) viewModel.handleIntent(PlanContract.Intent.EndSelection)
        }
    }

    LaunchedEffect(viewModel) {
        var undoJob: Job? = null
        // 탭을 떠나면 앞 스낵바를 닫는다 — 남으면 돌아온 뒤 새 안내를 막고, 실행 취소가 옛 drag에 쓴다.
        try {
            viewModel.sideEffect.collect { effect ->
                when (effect) {
                    // 엔트리가 떠나도(타이머 push) 안내가 남게 한다 — 뒤따르는 이동도 스낵바에 밀리지 않는다.
                    is PlanContract.SideEffect.ShowMessage -> activity.lifecycleScope.launch { onShowSnackbar(effect.message.resolve(context), null) }
                    PlanContract.SideEffect.NavigateToNotice -> onNavigateToNotice()
                    PlanContract.SideEffect.NavigateToSettings -> onNavigateToSettings()
                    is PlanContract.SideEffect.NavigateToChat -> onNavigateToChat(effect.toRequest(newRequestId()))
                    is PlanContract.SideEffect.NavigateToTimer -> onNavigateToTimer(effect.taskId)
                    is PlanContract.SideEffect.OpenCalendarEvent -> if (!context.openCalendarEvent(effect)) {
                        activity.lifecycleScope.launch { onShowSnackbar(eventOpenFailedText, null) }
                    }
                    // 놓기·길이 조절 쓰기가 실패하면 말없이 원래 자리로 돌린다. 그사이 다른 블록을 끌거나 놓았으면 그 상태는 둔다.
                    // 되돌림이 언제든지 줄 높이를 되돌리므로 그 변화도 타임라인 스크롤로 갚는다.
                    is PlanContract.SideEffect.DropFailed -> {
                        if (!effect.isEvent) drag.dropResizePending = true
                        if (drag.placedStartMinute != null && drag.lifted?.block?.id == effect.id) drag.clear()
                    }
                    // 호스트가 스낵바를 줄 세우므로 앞 undoJob을 취소해 닫아야 새 안내가 바로 뜬다.
                    is PlanContract.SideEffect.ShowUndo -> {
                        undoJob?.cancel()
                        undoJob = activity.lifecycleScope.launch {
                            if (onShowSnackbar(effect.message.resolve(context), undoLabel)) {
                                if (effect.message is PlanContract.UndoMessage.Placed || effect.message is PlanContract.UndoMessage.ToAnytime) {
                                    drag.dropResizePending = true
                                }
                                viewModel.handleIntent(PlanContract.Intent.Undo(effect.actionId))
                            }
                        }
                    }
                    is PlanContract.SideEffect.DismissUndo -> undoJob?.cancel()
                    is PlanContract.SideEffect.UndoFailed ->
                        activity.lifecycleScope.launch { onShowSnackbar(undoFailedText, null) }
                    // 길이 조절은 줄 높이를 바꾸지 않으므로 보정을 켜지 않는다 — 켜면 소비되지 않고 남아 무관한 높이 변화를 갚는다.
                    is PlanContract.SideEffect.ResizeFailed -> if (drag.placedResize != null) drag.clearResize(effect.id)
                }
            }
        } finally {
            undoJob?.cancel()
        }
    }

    LaunchedEffect(request?.id) { request?.let(viewModel::onExternalRequest) }

    PlanScreen(
        state = state,
        onIntent = viewModel::handleIntent,
        drag = drag,
    )
}

private fun PlanContract.UndoMessage.resolve(context: Context): String = when (this) {
    is PlanContract.UndoMessage.Placed -> context.getString(
        if (title.endsWithBatchim()) R.string.plan_snackbar_placed_batchim else R.string.plan_snackbar_placed,
        title,
        context.clockLabel(startTime),
    )
    is PlanContract.UndoMessage.Moved -> context.getString(
        if (startTime.minute == 0) R.string.plan_snackbar_moved else R.string.plan_snackbar_moved_minute,
        context.clockLabel(startTime),
    )
    PlanContract.UndoMessage.ToAnytime -> context.getString(R.string.plan_snackbar_moved_anytime)
    is PlanContract.UndoMessage.Resized -> context.getString(
        when {
            fromTop && minutesDelta > 0 -> R.string.plan_snackbar_lengthened_from
            fromTop -> R.string.plan_snackbar_shortened_from
            minutesDelta > 0 -> R.string.plan_snackbar_lengthened_until
            else -> R.string.plan_snackbar_shortened_until
        },
        abs(minutesDelta),
        context.clockLabel(edge),
    )
    is PlanContract.UndoMessage.TasksDeleted ->
        if (count > 1) {
            context.getString(R.string.plan_snackbar_deleted_count, count)
        } else {
            context.getString(R.string.plan_snackbar_deleted)
        }
    is PlanContract.UndoMessage.TasksMoved -> {
        val moved = if (count > 1) {
            // 날짜가 늘 '일'로 끝나 "로"가 붙는다.
            context.getString(R.string.plan_snackbar_moved_count, count, day.monthValue, day.dayOfMonth)
        } else {
            // 받침이 ㄹ이 아닌 요일(목·금) 뒤에는 "으로", 나머지(ㄹ 받침인 월·일 포함)는 "로"가 붙는다.
            val movedRes = when (day.dayOfWeek) {
                DayOfWeek.THURSDAY, DayOfWeek.FRIDAY -> R.string.plan_snackbar_moved_day_euro
                else -> R.string.plan_snackbar_moved_day_ro
            }
            context.getString(movedRes, day.monthValue, day.dayOfMonth, context.getString(day.dayOfWeek.labelRes()))
        }
        if (isReminderRejected) context.getString(R.string.plan_snackbar_moved_reminder_skipped, moved) else moved
    }
}

private fun String.endsWithBatchim(): Boolean {
    val last = lastOrNull() ?: return false
    return last in '가'..'힣' && (last - '가') % 28 != 0
}

private fun PlanContract.SideEffect.NavigateToChat.toRequest(id: String): ChatRequest = when (this) {
    is PlanContract.SideEffect.NavigateToChat.SplitTask -> ChatRequest.SplitTask(taskId, id, source)
    is PlanContract.SideEffect.NavigateToChat.AttachTasks -> ChatRequest.AttachTasks(taskIds, id, source)
}

// 사본 행의 일정 번호는 이 기기 안의 값이라 기기의 캘린더 앱이 그대로 연다. 반복 일정은 시각을 실어야 그 회차가 열린다.
private fun Context.openCalendarEvent(effect: PlanContract.SideEffect.OpenCalendarEvent): Boolean =
    try {
        startActivity(
            Intent(Intent.ACTION_VIEW, ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, effect.eventId))
                .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, effect.beginMillis)
                .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, effect.endMillis),
        )
        true
    } catch (_: ActivityNotFoundException) {
        false
    }
