package com.untangle.feature.plan

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import com.untangle.core.navigation.PlanTodayRequest
import com.untangle.core.ui.component.clockLabel
import com.untangle.core.ui.component.resolve
import com.untangle.feature.plan.presentation.PlanScreen
import com.untangle.feature.plan.presentation.PlanViewModel
import com.untangle.feature.plan.presentation.component.BlockDragState
import com.untangle.feature.plan.presentation.contract.PlanContract
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs
import com.untangle.core.navigation.PlanRoute as PlanNavKey

@Composable
fun PlanRoute(
    onNavigate: (NavKey) -> Unit,
    onShowSnackbar: suspend (String, String?) -> Boolean,
    pendingTodoId: String?,
    onPendingTodoConsumed: () -> Unit,
    pendingToday: PlanTodayRequest?,
    onPendingTodayConsumed: () -> Unit,
    onOpenTodoFromReminder: (String) -> Unit,
) {
    val activity = checkNotNull(LocalActivity.current as? ComponentActivity)
    // 탭 전환이 이 entry를 pop하므로 entry 범위 owner면 탭 왕복마다 VM이 새로 만들어진다 — Activity 범위로 둔다.
    val viewModel = hiltViewModel<PlanViewModel>(viewModelStoreOwner = activity)
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    // Activity 범위 VM의 초안은 엔트리가 pop돼도 남아 다음에 이 탭을 열 때 낡은 시트로 뜬다 — 회전은 초안을 지켜야 하므로 제외한다.
    DisposableEffect(viewModel) {
        onDispose {
            if (!activity.isChangingConfigurations) {
                viewModel.handleIntent(PlanContract.Intent.CloseAdd)
                viewModel.handleIntent(PlanContract.Intent.CloseEdit)
            }
        }
    }
    val context = LocalContext.current
    val undoLabel = stringResource(R.string.plan_snackbar_undo)
    val undoFailedText = stringResource(R.string.plan_snackbar_undo_failed)

    LifecycleResumeEffect(viewModel) {
        viewModel.handleIntent(PlanContract.Intent.Resumed)
        onPauseOrDispose {}
    }

    val drag = remember { BlockDragState() }

    LaunchedEffect(viewModel) {
        var undoJob: Job? = null
        // 탭을 떠나면 앞 스낵바를 닫는다 — 남으면 돌아온 뒤 새 안내를 막고, 실행 취소가 옛 drag에 쓴다.
        try {
            viewModel.sideEffect.collect { effect ->
                when (effect) {
                    // 엔트리가 떠나도(타이머 push) 안내가 남게 한다 — 뒤따르는 Navigate도 스낵바에 밀리지 않는다.
                    is PlanContract.SideEffect.ShowMessage -> activity.lifecycleScope.launch { onShowSnackbar(effect.message.resolve(context), null) }
                    is PlanContract.SideEffect.Navigate -> onNavigate(effect.key)
                    is PlanContract.SideEffect.OpenTodoFromReminder -> onOpenTodoFromReminder(effect.id)
                    // 놓기·길이 조절 쓰기가 실패하면 말없이 원래 자리로 돌린다. 그사이 다른 블록을 끌거나 놓았으면 그 상태는 둔다.
                    // 되돌림이 언제든지 줄 높이를 되돌리므로 그 변화도 타임라인 스크롤로 갚는다.
                    is PlanContract.SideEffect.DropFailed -> {
                        drag.dropResizePending = true
                        if (drag.placedStartMinute != null && drag.lifted?.block?.taskId == effect.taskId) drag.clear()
                    }
                    // 호스트가 스낵바를 줄 세우므로 앞 undoJob을 취소해 닫아야 새 안내가 바로 뜬다.
                    is PlanContract.SideEffect.ShowUndo -> {
                        undoJob?.cancel()
                        undoJob = activity.lifecycleScope.launch {
                            if (onShowSnackbar(effect.message.resolve(context), undoLabel)) {
                                if (effect.message is PlanContract.UndoMessage.Placed || effect.message is PlanContract.UndoMessage.ToAnytime) {
                                    drag.dropResizePending = true
                                }
                                viewModel.handleIntent(PlanContract.Intent.UndoDrop(effect.dropId))
                            }
                        }
                    }
                    is PlanContract.SideEffect.DismissUndo -> undoJob?.cancel()
                    is PlanContract.SideEffect.UndoFailed ->
                        activity.lifecycleScope.launch { onShowSnackbar(undoFailedText, null) }
                    // 길이 조절은 줄 높이를 바꾸지 않으므로 보정을 켜지 않는다 — 켜면 소비되지 않고 남아 무관한 높이 변화를 갚는다.
                    is PlanContract.SideEffect.ResizeFailed -> if (drag.placedResize != null) drag.clearResize(effect.taskId)
                }
            }
        } finally {
            undoJob?.cancel()
        }
    }

    LaunchedEffect(pendingTodoId) {
        val id = pendingTodoId ?: return@LaunchedEffect
        viewModel.handleIntent(PlanContract.Intent.OpenFromReminder(id))
        onPendingTodoConsumed()
    }

    LaunchedEffect(pendingToday) {
        val request = pendingToday ?: return@LaunchedEffect
        viewModel.handleIntent(
            when (request) {
                PlanTodayRequest.Open -> PlanContract.Intent.OpenToday
                PlanTodayRequest.Add -> PlanContract.Intent.OpenAddToday
            },
        )
        onPendingTodayConsumed()
    }

    PlanScreen(
        state = state,
        onIntent = viewModel::handleIntent,
        drag = drag,
    )
}

/** @param pendingTodoId 값이 아니라 [State]로 받는다 — 이유는 `todoEntry`의 `homeUncovered`와 같다. [pendingToday]도 같다. */
fun EntryProviderScope<NavKey>.planEntry(
    onNavigate: (NavKey) -> Unit,
    onShowSnackbar: suspend (String, String?) -> Boolean,
    pendingTodoId: State<String?>,
    onPendingTodoConsumed: () -> Unit,
    pendingToday: State<PlanTodayRequest?>,
    onPendingTodayConsumed: () -> Unit,
    onOpenTodoFromReminder: (String) -> Unit,
) {
    entry<PlanNavKey>(clazzContentKey = { PlanNavKey::class.java.name }) {
        PlanRoute(
            onNavigate = onNavigate,
            onShowSnackbar = onShowSnackbar,
            pendingTodoId = pendingTodoId.value,
            onPendingTodoConsumed = onPendingTodoConsumed,
            pendingToday = pendingToday.value,
            onPendingTodayConsumed = onPendingTodayConsumed,
            onOpenTodoFromReminder = onOpenTodoFromReminder,
        )
    }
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
}

private fun String.endsWithBatchim(): Boolean {
    val last = lastOrNull() ?: return false
    return last in '가'..'힣' && (last - '가') % 28 != 0
}
