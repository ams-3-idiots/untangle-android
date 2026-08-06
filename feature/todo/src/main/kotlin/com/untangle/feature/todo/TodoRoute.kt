package com.untangle.feature.todo

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import com.untangle.core.ui.LocalAnalyticsHelper
import com.untangle.core.ui.component.resolve
import com.untangle.feature.todo.presentation.TodoContract
import com.untangle.feature.todo.presentation.TodoScreen
import com.untangle.feature.todo.presentation.TodoViewModel
import kotlinx.coroutines.flow.first
import com.untangle.core.navigation.TodoRoute as TodoNavKey

/**
 * Todo 피처의 public 진입점(백스택 목적지) — 상태 수집·SideEffect 배선 후 stateless [TodoScreen]을
 * 렌더한다. 네비게이션·스낵바는 hoist(피처는 백스택도 Scaffold도 소유하지 않는다).
 *
 * @param onShowSnackbar `(message, actionLabel?) -> actionPerformed` —
 * [TodoContract.SideEffect.ShowUndoMessage]에 "실행취소"를 액션으로 넘기고, `true`(탭됨) 반환 시
 * effect의 `undo` intent를 ViewModel로 되쏜다.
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
    val analyticsHelper = LocalAnalyticsHelper.current

    // 목록 노출 1건 — **로딩이 끝난 첫 상태**에서 한 번. 진입 즉시 찍으면 아직 0인 개수가 기록돼
    // "목록을 봤는데 아무것도 안 했다"(가설 H)가 오염된다. `Unit` 키라 재구성·상태 변경으로는 다시
    // 돌지 않고, 컴포지션을 떠났다 돌아오면(보관함 왕복 등) 새 진입이라 다시 한 번 — 백스택 기반
    // `screen_view`와 발화 배수가 맞는다. ViewModel이 아니라 여기 있는 이유도 그 "진입당 1회"다
    // (ViewModel은 백스택에 남은 엔트리와 함께 살아남아 재진입을 보지 못한다).
    LaunchedEffect(Unit) {
        val loaded = snapshotFlow { state }.first { !it.isLoading }
        analyticsHelper.logTaskListViewed(
            visibleCount = loaded.totalCount,
            activeCount = loaded.active.size,
            subtaskVisibleCount = loaded.subtaskVisibleCount,
        )
    }

    // 홈 상태를 키에 함께 넣는 이유: 진입 직후엔 로딩이라 한 번은 그냥 흘러가고, 첫 Room 방출로
    // "오늘 0개"가 확정된 순간 다시 물어야 한다. 중복 발화는 ViewModel 게이트가 흡수한다.
    LaunchedEffect(autoOpenChatEnabled, state.isLoading, state.isEmpty) {
        if (autoOpenChatEnabled) viewModel.handleIntent(TodoContract.Intent.ConsiderAutoOpenChat)
    }

    // 코루틴 안에서는 `stringResource`(@Composable)를 부를 수 없어 밖에서 읽어 캡처한다. 도착분의
    // 문구는 값이 실려 오므로 수집 코루틴 안에서 `resolve(context)`로 푼다.
    val undoLabel = stringResource(R.string.todo_snackbar_undo)
    val context = LocalContext.current

    LaunchedEffect(viewModel) {
        viewModel.sideEffect.collect { effect ->
            when (effect) {
                is TodoContract.SideEffect.Navigate -> onNavigate(effect.key)
                is TodoContract.SideEffect.ShowUndoMessage ->
                    if (onShowSnackbar(effect.message.resolve(context), undoLabel)) {
                        viewModel.handleIntent(effect.undo)
                    }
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
