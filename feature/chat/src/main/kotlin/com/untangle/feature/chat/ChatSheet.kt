package com.untangle.feature.chat

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.core.navigation.ChatStartMode
import com.untangle.feature.chat.presentation.ChatContract
import com.untangle.feature.chat.presentation.ChatScreen
import com.untangle.feature.chat.presentation.ChatViewModel

/**
 * Public surface of the chat feature — the only public composable. Chat is a
 * navigation **leaf**: it is rendered as the *content* of an app-owned bottom sheet
 * (NIA SettingsDialog style), not as a NavDisplay entry. The app owns the sheet state;
 * chat never owns a back stack and never references another feature. The single outward
 * signal is [onDismiss].
 *
 * Stateful: obtains [ChatViewModel] via Hilt, subscribes to `uiState`, collects the one-shot
 * `ReportDone` effect, and renders the stateless [ChatScreen]. Route-only-public rule preserved —
 * everything under `presentation/` stays `internal`.
 *
 * **Snackbar hosting (documented exception, #134):** every other feature hoists notices to the app's
 * single `SnackbarHost` (NIA shape), but this overlay renders inside a `ModalBottomSheet` — its own
 * window — so an app-window snackbar is drawn *behind* the sheet and is never seen. Chat therefore
 * owns a sheet-local [SnackbarHostState] and overlays the host on top of [ChatScreen]. Its lifetime is
 * the sheet's, which is exactly right: the notices (신고 결과 · AI 호출 실패) only make sense while the
 * conversation is on screen.
 *
 * @param itemId optional todo this chat was opened for (null = a fresh conversation). A non-null id
 *   is **the target todo's id** (§5 (b) 쪼개기 진입): it is handed to the ViewModel once via
 *   [ChatContract.Intent.Enter] so Split is auto-selected — the ViewModel looks the id up in Room to
 *   resolve the target task's title for the context card (the overlay is not a NavDisplay entry, so
 *   there is no SavedStateHandle carrying it). Committed subtasks are filed under this id.
 * @param onboarding this open is the forced onboarding chat (#131 — the app's login gate opens the
 *   sheet with `onboarding = true` until the onboarding run completes). The ViewModel then rebuilds
 *   the transcript from the persisted onboarding stage instead of resetting to the idle greeting.
 * @param startMode 열자마자 진입할 플로우 (#141 — Revisit의 [오늘 할 일 정하기]가 `ChatRoute
 *   .startMode`로 전달). 지정하면 그 **모드 칩을 탭한 것과 똑같은** 상태로 시작한다(같은 코드 경로 —
 *   [ChatContract.Intent.Enter] 참조). null이면 **오늘 할 일 개수로 진입 플로우를 자동 판정**한다
 *   (#148 — 4모드 칩 picker는 은퇴했다). [onboarding]이 참일 때는 무시된다.
 * @param onDismiss host callback to close the sheet. Chat normally never triggers it from within
 *   (저장 continues the conversation, #100; there is no close button, #117) — the app wires it to the
 *   sheet's swipe/scrim `onDismissRequest`. The **single explicit exception** (#131): the onboarding
 *   [홈으로 가기] CTA emits [ChatContract.SideEffect.NavigateHome], which this sheet routes here.
 */
@Composable
fun ChatSheet(
    itemId: String?,
    onboarding: Boolean = false,
    startMode: ChatStartMode? = null,
    onDismiss: () -> Unit,
) {
    val viewModel: ChatViewModel = hiltViewModel()
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    // Enter fires once per sheet open. The overlay VM is Activity-scoped and persists across
    // open/close (Chat is an app-owned sheet, not a NavDisplay entry), so this guard — not a VM
    // field — is what makes "reset per open" correct: rememberSaveable survives a config change
    // (conversation preserved) but leaves the composition on dismiss, so re-opening re-fires Enter
    // and onEnter() resets state fresh. This kills BUG-1 (re-shown committed cards → duplicate
    // commit) and BUG-2 (stale context on 2nd+ entry).
    var initialized by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (!initialized) {
            initialized = true
            viewModel.handleIntent(ChatContract.Intent.Enter(itemId, onboarding, startMode))
        }
    }
    LaunchedEffect(viewModel) {
        viewModel.sideEffect.collect { effect ->
            when (effect) {
                // Snackbar cases — the sheet stays open: 담기 is state-driven (저장=대화 지속, #100)
                // and there is no dismiss from within (#117). Shown on the sheet-local host below,
                // because the app-window one is hidden behind this sheet (#134).
                //  - ReportDone (#91): the report result; the modal already closed via state.
                //  - ShowMessage (#120): an AI call failed; the conversation stays open so the user retries.
                is ChatContract.SideEffect.ReportDone -> snackbarHostState.showSnackbar(effect.message)
                is ChatContract.SideEffect.ShowMessage -> snackbarHostState.showSnackbar(effect.message)
                // 온보딩 완주 [홈으로 가기] (#131) — the one explicit dismiss exception (#117 계약의
                // 온보딩 전용 예외): route to the host's close callback.
                ChatContract.SideEffect.NavigateHome -> onDismiss()
            }
        }
    }

    Box {
        ChatScreen(
            state = state,
            onIntent = viewModel::handleIntent,
        )
        // Overlaid on the conversation and lifted clear of the input strip, so the notice never
        // covers the field the user types in (and the transcript doesn't reflow while it shows).
        // **인셋 소유권 일원화(#148)**: 예전엔 여기서도 `imePadding()`을 따로 걸었지만, 키보드
        // 인셋은 이제 [ChatScreen]의 콘텐츠 Column 한 곳만 소유한다 — 이 호스트(M3
        // `ModalBottomSheet`)가 이미 시트 컨테이너에 ime 패딩을 적용/소비해 시트 전체가 키보드
        // 위로 올라오므로, 이 스낵바도 그 조정된 영역 안에서 함께 올라온다. 입력 스트립 위에
        // 띄우는 위치(INPUT_STRIP_HEIGHT 오프셋) 의도는 그대로다.
        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(horizontal = UntangleTheme.dimens.gutter)
                .padding(bottom = INPUT_STRIP_HEIGHT + 8.dp),
        )
    }
}

/**
 * Height of `ChatInputStrip` — the shared input bar (56dp) plus its 8/14 vertical padding. Kept
 * here so the sheet-local snackbar can float directly above the strip without reflowing the
 * transcript; keep it in sync if the strip's paddings change.
 */
private val INPUT_STRIP_HEIGHT = 78.dp
