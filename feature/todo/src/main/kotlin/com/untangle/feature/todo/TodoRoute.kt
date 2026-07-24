package com.untangle.feature.todo

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import com.untangle.feature.todo.presentation.TodoContract
import com.untangle.feature.todo.presentation.TodoScreen
import com.untangle.feature.todo.presentation.TodoViewModel
import com.untangle.core.navigation.TodoRoute as TodoNavKey

/**
 * Todo 피처의 public 진입점(백스택 목적지) — 상태 수집·SideEffect 배선 후 stateless [TodoScreen]을
 * 렌더한다. 네비게이션·스낵바는 hoist(피처는 백스택도 Scaffold도 소유하지 않는다).
 *
 * @param onShowSnackbar `(message, actionLabel?) -> actionPerformed` — 일반 알림은 액션 `null`,
 * [TodoContract.SideEffect.ShowUndoMessage]는 "실행취소"를 넘기고 `true` 반환 시 effect의 `undo`
 * intent를 ViewModel로 되쏜다.
 * @param autoOpenChatEnabled 챗 자동 오픈 허용 신호 — 호스트만 아는 사실이라 주입받는다(판정·1회 가드는 ViewModel).
 */
@Composable
fun TodoRoute(
    onNavigate: (NavKey) -> Unit,
    onShowSnackbar: suspend (String, String?) -> Boolean,
    autoOpenChatEnabled: Boolean,
) {
    val viewModel: TodoViewModel = hiltViewModel()
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    // 홈 상태를 키에 함께 넣는 이유: 진입 직후엔 로딩이라 한 번은 그냥 흘러가고, 첫 Room 방출로
    // "오늘 0개"가 확정된 순간 다시 물어야 한다. 중복 발화는 ViewModel 게이트가 흡수한다.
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
 * app entry provider에 todo 목적지를 등록한다.
 *
 * @param autoOpenChatEnabled **값이 아니라 [State]로 받는다** — Nav3의 `NavDisplay`는 엔트리를
 * 백스택 내용으로만 `remember`하므로(1.1.3 `rememberDecoratedNavEntries`), 아래 `entry { }` 람다가
 * **값**을 캡처하면 백스택이 바뀌기 전까지 갱신되지 않는다. 회고가 화면을 덮은 첫 컴포지션의
 * `false`가 그대로 굳어 자동 오픈이 영영 막히므로, 스냅샷 상태로 건네 컴포즈 시점에 읽는다
 * (값이 바뀌면 이 엔트리만 재구성된다).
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
