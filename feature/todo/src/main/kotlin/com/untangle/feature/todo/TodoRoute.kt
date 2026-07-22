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
 * Public entry point for the todo feature — the only public composable surface.
 *
 * Stateful: obtains the [TodoViewModel] via Hilt, subscribes to `uiState`, collects
 * one-shot `sideEffect`s, and renders the stateless [TodoScreen]. Navigation is hoisted
 * through [onNavigate]; this feature owns no back stack and never references another
 * feature.
 *
 * User-facing messages are hoisted through [onShowSnackbar] — the app owns the single
 * [androidx.compose.material3.SnackbarHostState] on its Scaffold (NIA shape); this feature only maps
 * the one-shot notices ([TodoContract.SideEffect.ShowMessage] /
 * [TodoContract.SideEffect.ShowUndoMessage]) onto the callback and stays Scaffold-free.
 *
 * @param onShowSnackbar suspending host callback `(message, actionLabel?) -> actionPerformed`;
 * returns `true` when the optional action was tapped. Both parts are used: plain notices pass a
 * `null` action, while [TodoContract.SideEffect.ShowUndoMessage] passes "실행취소" and, on a `true`
 * return, fires the effect's `undo` intent back into the ViewModel (#138).
 * @param autoOpenChatEnabled 지금 챗을 **자동으로** 띄워도 되는 상황인지 (#148). 호스트만 알 수
 * 있는 사실이라(온보딩 챗이 강제로 떠 있는지·회고가 화면을 덮고 있는지) 밖에서 주입받는다. 여는
 * 조건(첫 방출 완료·오늘 0개)과 프로세스당 1회 가드는 ViewModel이 쥔다 — 여기서는 허용 신호만
 * 전달한다.
 */
@Composable
fun TodoRoute(
    onNavigate: (NavKey) -> Unit,
    onShowSnackbar: suspend (String, String?) -> Boolean,
    autoOpenChatEnabled: Boolean,
) {
    val viewModel: TodoViewModel = hiltViewModel()
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    // 오늘 할 일이 0개면 챗을 자동으로 띄운다 (#148). 홈 상태를 키에 함께 넣는 이유: 진입 직후엔
    // 아직 로딩이라 한 번은 그냥 흘러가고, 첫 Room 방출이 도착해 "오늘 0개"가 확정된 순간 다시
    // 물어야 하기 때문이다. 중복 발화는 ViewModel의 게이트가 흡수한다.
    LaunchedEffect(autoOpenChatEnabled, state.isLoading, state.isEmpty) {
        if (autoOpenChatEnabled) viewModel.handleIntent(TodoContract.Intent.ConsiderAutoOpenChat)
    }

    LaunchedEffect(viewModel) {
        viewModel.sideEffect.collect { effect ->
            when (effect) {
                is TodoContract.SideEffect.Navigate -> onNavigate(effect.key)
                is TodoContract.SideEffect.ShowMessage ->
                    onShowSnackbar(effect.message, null)
                // 실행취소 (#138): the effect carries its own reverse intent — show it with the
                // action label and, when tapped, send that intent straight back.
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
 * Registers the todo destination in the app's Nav3 entry provider. The app threads its
 * shared snackbar host through [onShowSnackbar] so this back-stack destination can surface
 * messages on the app-level Scaffold host.
 *
 * @param autoOpenChatEnabled 챗 자동 오픈 허용 신호 (#148) — **값이 아니라 [State]로 받는다.**
 * Nav3의 `NavDisplay`는 엔트리를 백스택 내용으로만 `remember`하므로(1.1.3
 * `rememberDecoratedNavEntries`), 아래 `entry { }` 람다가 **값**을 캡처하면 백스택이 바뀌기 전까지
 * 갱신되지 않는다. 회고가 화면을 덮은 첫 컴포지션의 `false`가 그대로 굳어 자동 오픈이 영영 막히는
 * 실패로 이어지므로, 스냅샷 상태로 건네 컴포즈 시점에 읽는다(값이 바뀌면 이 엔트리만 재구성된다).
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
