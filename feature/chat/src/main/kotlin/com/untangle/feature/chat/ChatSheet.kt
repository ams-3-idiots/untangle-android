package com.untangle.feature.chat

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.core.navigation.ChatStartMode
import com.untangle.core.ui.TrackScreenViewEvent
import com.untangle.core.ui.component.resolve
import com.untangle.feature.chat.presentation.ChatContract
import com.untangle.feature.chat.presentation.ChatScreen
import com.untangle.feature.chat.presentation.ChatViewModel

/**
 * The chat feature's only public composable. Chat is a navigation **leaf** — rendered as the
 * *content* of an app-owned bottom sheet, not a NavDisplay entry; the app owns the sheet state and
 * chat never references another feature. 모듈 계약 정본: feature/chat/CLAUDE.md.
 *
 * **Snackbar hosting (documented exception):** this overlay renders inside a `ModalBottomSheet` —
 * its own window — so an app-window snackbar is drawn *behind* the sheet and is never seen. Chat
 * therefore owns a sheet-local [SnackbarHostState] and overlays the host on top of [ChatScreen];
 * its lifetime is the sheet's (신고 결과·AI 실패 알림은 대화가 떠 있는 동안만 의미가 있다).
 *
 * @param itemId 쪼개기 컨텍스트로 열린 대상 할일의 id(§5 (b)); null = 새 대화. Enter로 1회
 *   전달된다(오버레이는 NavDisplay entry가 아니라 SavedStateHandle이 실어 오지 않는다).
 * @param onboarding 강제 온보딩 챗 진입(app 로그인 게이트가 연다).
 * @param startMode 열자마자 진입할 플로우 — 모드 칩 탭과 똑같은 코드 경로. null이면 오늘 할 일
 *   개수로 자동 판정, [onboarding]이 참이면 무시된다.
 * @param onDismiss 시트를 닫는 host 콜백. chat은 내부에서 발화하지 않는다(저장=대화 지속, 닫기=
 *   스와이프/스크림) — 유일한 예외는 온보딩 [홈으로 가기]의 [ChatContract.SideEffect.NavigateHome].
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
    val context = LocalContext.current

    // 챗은 NavDisplay entry가 아니라 app이 여는 시트라 백스택 기반 화면 조회 계측이 닿지 않는다 —
    // 코어 액션 화면이므로 여기서 직접 찍는다. 강제 온보딩 챗은 같은 화면이지만 다른 구간이다.
    TrackScreenViewEvent(if (onboarding) SCREEN_CHAT_ONBOARDING else SCREEN_CHAT)

    // 닫힘 신호: 컴포지션 종료 = 스와이프/스크림/홈 CTA. 설정 변경(회전 등)의 재생성은 닫힘이 아니라
    // 세션이 이어지므로 걸러낸다 — 여기서 새면 끝나지 않은 쪼개기가 이탈로 오기록된다.
    DisposableEffect(context) {
        onDispose {
            if (context.findActivity()?.isChangingConfigurations != true) {
                viewModel.handleIntent(ChatContract.Intent.SheetClosed)
            }
        }
    }

    // Enter fires once per sheet open. 오버레이 VM은 Activity 스코프라 open/close를 넘어 살아남으므로
    // "오픈당 리셋"은 VM 필드가 아니라 이 가드가 만든다: rememberSaveable은 config change엔 살아남고
    // dismiss엔 컴포지션과 함께 사라져, 재오픈이 Enter를 다시 쏘고 onEnter가 상태를 리셋한다(없으면
    // 재담기 중복 저장·재진입 stale 컨텍스트가 생긴다).
    var initialized by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (!initialized) {
            initialized = true
            viewModel.handleIntent(ChatContract.Intent.Enter(itemId, onboarding, startMode))
        }
    }
    // 문구는 값이 실려 오므로 수집 코루틴 안에서 `resolve(context)`로 푼다.
    LaunchedEffect(viewModel) {
        viewModel.sideEffect.collect { effect ->
            when (effect) {
                is ChatContract.SideEffect.ReportDone ->
                    snackbarHostState.showSnackbar(effect.message.resolve(context))
                is ChatContract.SideEffect.ShowMessage ->
                    snackbarHostState.showSnackbar(effect.message.resolve(context))
                ChatContract.SideEffect.NavigateHome -> onDismiss()
            }
        }
    }

    Box {
        ChatScreen(
            state = state,
            onIntent = viewModel::handleIntent,
        )
        // 입력 스트립 위에 띄워(INPUT_STRIP_HEIGHT 오프셋) 입력 필드를 가리지 않고 transcript도
        // reflow하지 않는다. 여기에 `imePadding()`을 다시 걸지 않는다 — 키보드 인셋은 [ChatScreen]의
        // 콘텐츠 Column 한 곳만 소유하며, 이 호스트는 시트의 ime 조정 영역 안이라 함께 올라온다.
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

/** 화면 조회 이름 — 리포트의 값이라 심볼이 아니라 이 문자열이 계약이다. */
private const val SCREEN_CHAT = "chat"
private const val SCREEN_CHAT_ONBOARDING = "chat_onboarding"

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
