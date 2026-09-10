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
 * 스낵바를 시트가 직접 호스팅한다 — 챗은 자체 window(`ModalBottomSheet`)라 app window의 스낵바는
 * 시트 **뒤에** 그려져 보이지 않는다.
 *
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

    // 설정 변경 재생성은 닫힘이 아니다 — 걸러내지 않으면 이어지는 세션이 이탈로 오기록된다.
    DisposableEffect(context) {
        onDispose {
            if (context.findActivity()?.isChangingConfigurations != true) {
                viewModel.handleIntent(ChatContract.Intent.SheetClosed)
            }
        }
    }

    // "오픈당 1회 리셋"을 만드는 건 VM 필드가 아니라 이 가드다 — 오버레이 VM은 Activity 스코프라
    // open/close를 넘어 살아남고, 없으면 재담기 중복 저장·재진입 stale 컨텍스트가 생긴다.
    var initialized by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (!initialized) {
            initialized = true
            // 홈 카드 [쪼개기]는 이어가던 대화 위에 `{제목} 쪼개줘` 턴 하나를 얹는다 — 진입 자체는
            // 인자 없는 열기와 같고(복원·진입 판정·플래그 정리), 옛 `Enter(itemId)` 분해 경로는
            // 새 경로에서 쓰지 않는다(#309에서 삭제).
            viewModel.handleIntent(ChatContract.Intent.Enter(null, onboarding, startMode))
            if (itemId != null) {
                viewModel.handleIntent(ChatContract.Intent.EnterSplitTarget(itemId))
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
                ChatContract.SideEffect.NavigateHome -> onDismiss()
            }
        }
    }

    Box {
        ChatScreen(
            state = state,
            onIntent = viewModel::handleIntent,
        )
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

private const val SCREEN_CHAT = "chat"
private const val SCREEN_CHAT_ONBOARDING = "chat_onboarding"

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
