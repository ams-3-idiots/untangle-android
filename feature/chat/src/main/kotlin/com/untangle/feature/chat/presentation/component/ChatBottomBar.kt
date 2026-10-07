package com.untangle.feature.chat.presentation.component

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.core.ui.component.UntangleInputBar
import com.untangle.feature.chat.R
import com.untangle.feature.chat.presentation.contract.ChatContract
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
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                start = UntangleTheme.dimens.gutter,
                end = UntangleTheme.dimens.gutter,
                top = UntangleTheme.dimens.space3,
                bottom = UntangleTheme.dimens.space5,
            ),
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
        verticalArrangement = Arrangement.spacedBy(UntangleTheme.dimens.space3),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = UntangleTheme.dimens.gutter)
            .padding(top = UntangleTheme.dimens.space1, bottom = UntangleTheme.dimens.space2),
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
        state.splitPickVisible -> R.string.chat_input_placeholder_split_pick
        state.sessionHistory.history.lastOrNull { it is MessageUiState.Ai || it is MessageUiState.User }
            .let { it is MessageUiState.Ai && it.id == DUMP_INTRO_ID } ->
            R.string.chat_input_placeholder_dump
        else -> R.string.chat_input_placeholder_default
    },
)
