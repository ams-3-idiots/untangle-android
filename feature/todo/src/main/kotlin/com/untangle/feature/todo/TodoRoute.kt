package com.untangle.feature.todo

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.platform.LocalContext
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import com.untangle.core.ui.LocalAnalyticsHelper
import com.untangle.core.ui.component.resolve
import com.untangle.feature.todo.presentation.contract.TodoContract
import com.untangle.feature.todo.presentation.contract.state.TodoHomeUiState
import com.untangle.feature.todo.presentation.TodoScreen
import com.untangle.feature.todo.presentation.TodoViewModel
import kotlinx.coroutines.flow.first
import com.untangle.core.navigation.TodoRoute as TodoNavKey

@Composable
fun TodoRoute(
    onNavigate: (NavKey) -> Unit,
    onShowSnackbar: suspend (String, String?) -> Boolean,
    homeUncovered: Boolean,
    pendingTodoId: String?,
    onPendingTodoConsumed: () -> Unit,
) {
    val viewModel: TodoViewModel = hiltViewModel()
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val analyticsHelper = LocalAnalyticsHelper.current
    val context = LocalContext.current

    // **로딩이 끝난 첫 상태**에서 진입당 1회. 진입 즉시 찍으면 아직 0인 개수가 기록돼 "목록을 봤는데
    // 아무것도 안 했다" 집계가 오염된다. ViewModel이 아니라 여기 있는 이유도 그 "진입당 1회"다
    // (ViewModel은 백스택에 남은 엔트리와 함께 살아남아 재진입을 보지 못한다).
    LaunchedEffect(Unit) {
        val loaded = snapshotFlow { state }.first { it.home !is TodoHomeUiState.Loading }
        val success = loaded.home as? TodoHomeUiState.Success
        analyticsHelper.logTaskListViewed(
            visibleCount = success?.totalCount ?: 0,
            activeCount = success?.active?.size ?: 0,
            subtaskVisibleCount = success?.subtaskVisibleCount ?: 0,
        )
    }

    // 홈 상태를 키에 함께 넣는 이유: 진입 직후엔 로딩이라 한 번은 그냥 흘러가고, 첫 Room 방출로
    // "오늘 0개"가 확정된 순간 다시 물어야 한다.
    LaunchedEffect(homeUncovered, state.home is TodoHomeUiState.Loading, state.home is TodoHomeUiState.Empty) {
        if (homeUncovered) viewModel.handleIntent(TodoContract.Intent.ConsiderAutoOpenChat)
    }

    // 챗 브레인덤프로 저장된 할 일도 대상이라, 오버레이가 걷혀 홈이 드러나는 순간 다시 판정한다
    // (홈에서 직접 추가한 경우는 ViewModel이 삽입 직후에 이미 물었다).
    LaunchedEffect(homeUncovered, state.home is TodoHomeUiState.Loading) {
        if (homeUncovered && state.home !is TodoHomeUiState.Loading) {
            viewModel.handleIntent(TodoContract.Intent.ConsiderFeedbackPrompt)
        }
    }

    LaunchedEffect(pendingTodoId) {
        val id = pendingTodoId ?: return@LaunchedEffect
        viewModel.handleIntent(TodoContract.Intent.OpenFromReminder(id))
        onPendingTodoConsumed()
    }

    LaunchedEffect(viewModel) {
        viewModel.sideEffect.collect { effect ->
            when (effect) {
                is TodoContract.SideEffect.Navigate -> onNavigate(effect.key)
                // 안내가 커밋 결과라 시트가 아니라 홈 위에 뜬다 — ✓와 함께 시트는 이미 닫혔다.
                is TodoContract.SideEffect.ShowMessage ->
                    onShowSnackbar(effect.message.resolve(context), null)
            }
        }
    }

    TodoScreen(
        state = state,
        onIntent = viewModel::handleIntent,
    )
}

/**
 * @param homeUncovered 회고·온보딩 챗·챗 오버레이가 홈을 덮고 있지 않다. **값이 아니라 [State]로 받는다** — Nav3의 `NavDisplay`는 엔트리를
 * 백스택 내용으로만 `remember`하므로(1.1.3 `rememberDecoratedNavEntries`), 아래 `entry { }` 람다가
 * **값**을 캡처하면 백스택이 바뀌기 전까지 갱신되지 않는다. 회고가 화면을 덮은 첫 컴포지션의
 * `false`가 그대로 굳어 자동 오픈이 영영 막히므로, 스냅샷 상태로 건네 컴포즈 시점에 읽는다
 * (값이 바뀌면 이 엔트리만 재구성된다).
 */
fun EntryProviderScope<NavKey>.todoEntry(
    onNavigate: (NavKey) -> Unit,
    onShowSnackbar: suspend (String, String?) -> Boolean,
    homeUncovered: State<Boolean>,
    pendingTodoId: State<String?>,
    onPendingTodoConsumed: () -> Unit,
) {
    entry<TodoNavKey> {
        TodoRoute(
            onNavigate = onNavigate,
            onShowSnackbar = onShowSnackbar,
            homeUncovered = homeUncovered.value,
            pendingTodoId = pendingTodoId.value,
            onPendingTodoConsumed = onPendingTodoConsumed,
        )
    }
}
