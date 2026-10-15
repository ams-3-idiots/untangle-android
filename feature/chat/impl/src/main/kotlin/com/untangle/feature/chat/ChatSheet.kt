package com.untangle.feature.chat

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.core.ui.TrackScreenViewEvent
import com.untangle.core.ui.component.resolve
import com.untangle.feature.chat.presentation.ChatScreen
import com.untangle.feature.chat.presentation.ChatViewModel
import com.untangle.feature.chat.presentation.contract.ChatContract

/**
 * 스낵바를 시트가 직접 호스팅한다 — 챗은 자체 window(`ModalBottomSheet`)라 app window의 스낵바는
 * 시트 **뒤에** 그려져 보이지 않는다.
 */
@Composable
internal fun ChatSheet(
    itemId: String?,
    splitIntro: Boolean,
    onDismiss: () -> Unit,
    onOpened: () -> Unit,
    onNavigateToPlanDay: (date: String) -> Unit,
    onNavigateToTodo: () -> Unit,
) {
    val viewModel: ChatViewModel = hiltViewModel()
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current

    // 챗은 NavDisplay entry가 아니라 오버레이 시트라 백스택 기반 화면 조회 계측이 닿지 않는다.
    TrackScreenViewEvent(SCREEN_CHAT)

    DisposableEffect(viewModel) {
        if (viewModel.onSheetShown()) onOpened()
        onDispose {
            if (context.activity()?.isChangingConfigurations != true) viewModel.onSheetClosed()
        }
    }

    // "오픈당 1회 리셋"을 만드는 건 VM 필드가 아니라 이 가드다 — 오버레이 VM은 Activity 스코프라
    // open/close를 넘어 살아남고, 없으면 재담기 중복 저장·재진입 stale 컨텍스트가 생긴다.
    var initialized by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (!initialized) {
            initialized = true
            // 수정 시트 [쪼개기]는 이어가던 대화 위에 `{제목} 쪼개줘` 턴 하나를 얹는다 — 진입 자체는
            // 인자 없는 열기와 같다(복원·진입 조회).
            viewModel.handleIntent(ChatContract.Intent.Enter)
            if (itemId != null) {
                viewModel.handleIntent(ChatContract.Intent.EnterSplitTarget(itemId))
            } else if (splitIntro) {
                viewModel.handleIntent(ChatContract.Intent.EnterSplitIntro)
            }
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
                is ChatContract.SideEffect.NavigateToPlanDay -> onNavigateToPlanDay(effect.date)
                ChatContract.SideEffect.NavigateToTodo -> onNavigateToTodo()
            }
        }
    }

    Box {
        ChatScreen(
            state = state,
            onIntent = viewModel::handleIntent,
            handle = { ChatHandle() },
            onClose = onDismiss,
        )
        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(horizontal = UntangleTheme.dimens.gutter)
                .padding(
                    bottom = UntangleTheme.dimens.space14 + UntangleTheme.dimens.space3 +
                        UntangleTheme.dimens.space5 + UntangleTheme.dimens.space2,
                ),
        )
    }
}

@Composable
private fun ChatHandle() {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = UntangleTheme.dimens.space3),
    ) {
        Box(
            modifier = Modifier
                .size(width = UntangleTheme.dimens.space12, height = HANDLE_HEIGHT)
                .clip(UntangleTheme.shapes.pill)
                .background(UntangleTheme.colors.label.assistive),
        )
    }
}

private val HANDLE_HEIGHT = 6.dp

private const val SCREEN_CHAT = "chat"

private tailrec fun Context.activity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.activity()
    else -> null
}
