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
import com.untangle.feature.chat.presentation.ChatContract
import com.untangle.feature.chat.presentation.ChatScreen
import com.untangle.feature.chat.presentation.ChatViewModel

/**
 * 스낵바를 시트가 직접 호스팅한다 — 챗은 자체 window(`ModalBottomSheet`)라 app window의 스낵바는
 * 시트 **뒤에** 그려져 보이지 않는다.
 *
 * @param startMode 열자마자 진입할 플로우. null이면 오늘 할 일 개수로 자동 판정하고, [onboarding]이
 *   참이면 무시된다.
 * @param onDismiss chat은 이걸 내부에서 발화하지 않는다(저장=대화 지속, 닫기=스와이프/스크림) —
 *   유일한 예외가 온보딩 [홈으로 가기]다.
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

    // 챗은 NavDisplay entry가 아니라 app이 여는 시트라 백스택 기반 화면 조회 계측이 닿지 않는다.
    TrackScreenViewEvent(if (onboarding) SCREEN_CHAT_ONBOARDING else SCREEN_CHAT)

    // 설정 변경(회전 등)의 재생성은 닫힘이 아니라 세션이 이어지는 것이라 걸러낸다 — 여기서 새면
    // 끝나지 않은 쪼개기가 이탈로 오기록된다.
    DisposableEffect(context) {
        onDispose {
            if (context.findActivity()?.isChangingConfigurations != true) {
                viewModel.handleIntent(ChatContract.Intent.SheetClosed)
            }
        }
    }

    // 오버레이 VM은 Activity 스코프라 open/close를 넘어 살아남는다 — "오픈당 1회 리셋"을 만드는 건
    // VM 필드가 아니라 이 가드다(rememberSaveable은 config change엔 살아남고 dismiss엔 사라진다).
    // 없으면 재담기 중복 저장·재진입 stale 컨텍스트가 생긴다.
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
                is ChatContract.SideEffect.ReportDone -> snackbarHostState.showSnackbar(effect.message)
                is ChatContract.SideEffect.ShowMessage -> snackbarHostState.showSnackbar(effect.message)
                ChatContract.SideEffect.NavigateHome -> onDismiss()
            }
        }
    }

    Box {
        ChatScreen(
            state = state,
            onIntent = viewModel::handleIntent,
        )
        // 여기에 `imePadding()`을 다시 걸지 않는다 — 키보드 인셋은 [ChatScreen]의 콘텐츠 Column
        // 한 곳만 소유하며, 이 호스트는 시트의 ime 조정 영역 안이라 함께 올라온다.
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

/** `ChatInputStrip`의 실측 높이(입력바 56 + 상하 패딩) — 스트립 패딩이 바뀌면 동반 수정. */
private val INPUT_STRIP_HEIGHT = 78.dp

/** 심볼이 아니라 이 문자열이 계약 — 리포트에 그대로 실린다. */
private const val SCREEN_CHAT = "chat"
private const val SCREEN_CHAT_ONBOARDING = "chat_onboarding"

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
