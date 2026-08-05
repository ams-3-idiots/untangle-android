package com.untangle.feature.todo

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.snapshotFlow
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import com.untangle.core.ui.LocalAnalyticsHelper
import com.untangle.feature.todo.presentation.TodoContract
import com.untangle.feature.todo.presentation.TodoScreen
import com.untangle.feature.todo.presentation.TodoViewModel
import kotlinx.coroutines.flow.first
import com.untangle.core.navigation.TodoRoute as TodoNavKey

/**
 * @param onShowSnackbar `(message, actionLabel?) -> actionPerformed` — 반환 `true`는 액션이 눌렸다는 뜻.
 * @param autoOpenChatEnabled 호스트만 아는 사실이라 주입받는다(판정·1회 가드는 ViewModel).
 */
@Composable
fun TodoRoute(
    onNavigate: (NavKey) -> Unit,
    onShowSnackbar: suspend (String, String?) -> Boolean,
    autoOpenChatEnabled: Boolean,
) {
    val viewModel: TodoViewModel = hiltViewModel()
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val analyticsHelper = LocalAnalyticsHelper.current

    // **로딩이 끝난 첫 상태**에서 한 번 — 진입 즉시 찍으면 아직 0인 개수가 기록된다. ViewModel이
    // 아니라 여기 있는 이유는 "진입당 1회"라서다(ViewModel은 백스택에 남아 재진입을 보지 못한다).
    LaunchedEffect(Unit) {
        val loaded = snapshotFlow { state }.first { !it.isLoading }
        analyticsHelper.logTaskListViewed(
            visibleCount = loaded.totalCount,
            activeCount = loaded.active.size,
            subtaskVisibleCount = loaded.subtaskVisibleCount,
        )
    }

    // 홈 상태를 키에 넣는 이유: 진입 직후엔 로딩이라 한 번 흘러가고, 첫 Room 방출로 "오늘 0개"가
    // 확정된 순간 다시 물어야 한다. 중복 발화는 ViewModel 게이트가 흡수한다.
    LaunchedEffect(autoOpenChatEnabled, state.isLoading, state.isEmpty) {
        if (autoOpenChatEnabled) viewModel.handleIntent(TodoContract.Intent.ConsiderAutoOpenChat)
    }

    LaunchedEffect(viewModel) {
        viewModel.sideEffect.collect { effect ->
            when (effect) {
                is TodoContract.SideEffect.Navigate -> onNavigate(effect.key)
                is TodoContract.SideEffect.ShowMessage ->
                    onShowSnackbar(effect.message, null)
                is TodoContract.SideEffect.ShowUndoMessage ->
                    if (onShowSnackbar(effect.message, "실행취소")) viewModel.handleIntent(effect.undo)
            }
        }
    }

    TodoScreen(
        state = state,
        onIntent = viewModel::handleIntent,
    )
}

/**
 * @param autoOpenChatEnabled **값이 아니라 [State]로 받는다** — `NavDisplay`는 엔트리를 백스택
 * 내용으로만 `remember`하므로 `entry { }` 람다가 값을 캡처하면 백스택이 바뀌기 전까지 갱신되지
 * 않는다(회고가 덮은 첫 컴포지션의 `false`가 굳어 자동 오픈이 영영 막힌다).
 */
fun EntryProviderScope<NavKey>.todoEntry(
    onNavigate: (NavKey) -> Unit,
    onShowSnackbar: suspend (String, String?) -> Boolean,
    autoOpenChatEnabled: State<Boolean>,
) {
    entry<TodoNavKey> {
        TodoRoute(
            onNavigate = onNavigate,
            onShowSnackbar = onShowSnackbar,
            autoOpenChatEnabled = autoOpenChatEnabled.value,
        )
    }
}
