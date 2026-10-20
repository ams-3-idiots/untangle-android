package com.untangle.feature.chat.presentation.component

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.untangle.core.designsystem.component.UntangleIconSize
import com.untangle.core.designsystem.component.pressScaleClickable
import com.untangle.core.designsystem.icon.UntangleIcons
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
    onMicClick: () -> Unit,
) {
    UntangleInputBar(
        onSend = { onIntent(ChatContract.Intent.SendTurn(it)) },
        value = state.draft,
        onValueChange = { onIntent(ChatContract.Intent.ChangeDraft(it)) },
        placeholder = if (state.listening) {
            stringResource(R.string.chat_input_placeholder_listening)
        } else {
            placeholderFor(state)
        },
        leadingIcon = if (state.listening) Icons.Rounded.Stop else Icons.Rounded.Mic,
        onLeadingClick = onMicClick.takeIf { state.voiceAvailable },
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
 * 표면이라 키보드 노출과 무관하게 보여야 한다 — 렌더 가드는 ChatScreen). 자유 입력은 그대로 병행된다.
 * 접힘은 그 턴의 보기 선택이라 저장하지 않고, 새 선택지가 오면 펼친 채로 다시 시작한다.
 */
@Composable
internal fun SplitOptionsPanel(
    options: List<String>,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var collapsed by rememberSaveable(options) { mutableStateOf(false) }
    Column(
        verticalArrangement = Arrangement.spacedBy(UntangleTheme.dimens.space3),
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = UntangleTheme.dimens.gutter)
            .padding(top = UntangleTheme.dimens.space1, bottom = UntangleTheme.dimens.space2),
    ) {
        OptionsFoldToggle(
            collapsed = collapsed,
            count = options.size,
            onClick = { collapsed = !collapsed },
        )
        if (!collapsed) {
            options.forEach { option ->
                ChoicePill(label = option, onClick = { onSelect(option) })
            }
        }
    }
}

@Composable
private fun OptionsFoldToggle(collapsed: Boolean, count: Int, onClick: () -> Unit) {
    val color = UntangleTheme.colors.label.secondary
    Row(
        horizontalArrangement = Arrangement.spacedBy(UntangleTheme.dimens.space1, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .pressScaleClickable(onClick = onClick)
            .padding(vertical = UntangleTheme.dimens.space1),
    ) {
        Text(
            text = if (collapsed) {
                stringResource(R.string.chat_options_expand, count)
            } else {
                stringResource(R.string.chat_options_collapse)
            },
            style = UntangleTheme.typography.caption1,
            color = color,
        )
        Icon(
            imageVector = if (collapsed) UntangleIcons.ArrowUp else UntangleIcons.ArrowDown,
            contentDescription = null,
            tint = color,
            modifier = Modifier.size(UntangleIconSize.small),
        )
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
