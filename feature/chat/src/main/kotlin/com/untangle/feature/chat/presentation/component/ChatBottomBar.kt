package com.untangle.feature.chat.presentation.component

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.core.ui.component.UntangleInputBar
import com.untangle.feature.chat.R
import com.untangle.feature.chat.presentation.ChatContract
import com.untangle.feature.chat.presentation.contract.constants.DUMP_INTRO_ID
import com.untangle.feature.chat.presentation.contract.state.MessageUiState

/* --------------------------------------------------------------------------------------
 * Input strip — 대화 캔버스(background.gray) 위에 그대로 얹히는 core:ui UntangleInputBar.
 * **흰 표면은 입력바 pill만 소유한다**: 스트립에 배경·상단 hairline을 두면 그 블록이 바로 위의 AI
 * 고지까지 감싸 "고지가 입력바에 묶여 있다"로 읽힌다(필드 가독성은 pill이 이미 담보한다).
 * ------------------------------------------------------------------------------------ */

@Composable
internal fun ChatInputStrip(
    state: ChatContract.State,
    onIntent: (ChatContract.Intent) -> Unit,
) {
    UntangleInputBar(
        onSend = { onIntent(ChatContract.Intent.SendTurn(it)) },
        placeholder = placeholderFor(state),
        maxLines = 4,
        // 자유 입력이 무의미한 단계에선 필드를 닫는다 — 입력해도 반응 없는 커서는 "고장난 화면"으로
        // 읽히고, 왜 못 쓰는지는 placeholder가 말한다.
        enabled = state.inputEnabled,
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 14.dp),
    )
}

/**
 * Split 질문 턴의 응답 선택지 — transcript가 아니라 입력 스트립 **위 고정 패널**에 그린다(액션
 * 표면이라 키보드 노출과 무관하게 보여야 한다 — 렌더 가드는 ChatScreen). 탭 = 즉시 전송이라
 * pressed 하이라이트는 순간 피드백일 뿐 선택 상태가 아니다. 자유 입력은 그대로 병행된다.
 */
@Composable
internal fun SplitOptionsPanel(
    options: List<String>,
    onSelect: (String) -> Unit,
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = UntangleTheme.dimens.gutter)
            // 위 여백은 아래보다 넓다 — 첫 pill이 방금 온 질문 버블에 바싹 붙으면 답을 고르기 전에
            // 무엇을 묻는지가 먼저 읽히지 않는다.
            .padding(top = UntangleTheme.dimens.space5, bottom = 8.dp),
    ) {
        options.forEach { option ->
            ChoicePill(label = option, onClick = { onSelect(option) })
        }
    }
}

/**
 * [쏟아내기] 판별을 파생 필드가 아니라 히스토리 꼬리로 하는 이유: 안내 버블 뒤에 사용자 발화가
 * 하나라도 붙으면 그 단계가 끝난 것이라, "마지막 발화가 그 안내인가"가 곧 그 조건이다.
 */
@Composable
private fun placeholderFor(state: ChatContract.State): String = stringResource(
    when {
        state.splitCandidates != null -> R.string.chat_input_placeholder_split_pick
        state.history.lastOrNull { it is MessageUiState.Ai || it is MessageUiState.User }
            .let { it is MessageUiState.Ai && it.id == DUMP_INTRO_ID } ->
            R.string.chat_input_placeholder_dump
        state.resumed -> R.string.chat_input_placeholder_resume
        state.onboarding -> R.string.chat_input_placeholder_onboarding_ask
        else -> R.string.chat_input_placeholder_default
    },
)
