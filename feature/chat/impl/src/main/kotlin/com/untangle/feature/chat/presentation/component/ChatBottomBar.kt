package com.untangle.feature.chat.presentation.component

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import com.untangle.core.ui.component.appLocale
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.untangle.core.designsystem.component.UntangleIconButton
import com.untangle.core.designsystem.component.UntangleIconButtonStyle
import com.untangle.core.designsystem.component.UntangleIconSize
import com.untangle.core.designsystem.component.pressScaleClickable
import com.untangle.core.designsystem.icon.UntangleIcons
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.core.ui.component.UntangleDeleteButton
import com.untangle.feature.chat.R
import com.untangle.feature.chat.presentation.VOICE_LEVEL_SLOTS
import com.untangle.feature.chat.presentation.contract.ChatContract
import com.untangle.feature.chat.presentation.contract.VoiceBarUiState
import com.untangle.feature.chat.presentation.contract.constants.DUMP_INTRO_ID
import com.untangle.feature.chat.presentation.contract.state.MessageUiState

/* --------------------------------------------------------------------------------------
 * Input strip — 대화 캔버스(background.gray) 위에 그대로 얹히는 ChatInputBar.
 * **흰 표면은 입력바 pill만 소유한다**: 스트립에 배경·상단 hairline을 두면 그 블록이 바로 위의 AI
 * 고지까지 감싸 "고지가 입력바에 묶여 있다"로 읽힌다(필드 가독성은 pill이 이미 담보한다).
 * ------------------------------------------------------------------------------------ */

@Composable
internal fun ChatInputStrip(
    state: ChatContract.State,
    onIntent: (ChatContract.Intent) -> Unit,
    onMicClick: () -> Unit,
    onVoiceRequest: (requestId: String, draftEmpty: Boolean) -> Unit,
) {
    val modifier = Modifier
        .fillMaxWidth()
        .padding(
            start = UntangleTheme.dimens.gutter,
            end = UntangleTheme.dimens.gutter,
            bottom = UntangleTheme.dimens.space3,
        )
    // 녹음 바·묶음 패널로 입력바가 컴포지션에서 빠져도 쓰던 글이 남도록 이 스트립이 든다.
    var field by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue()) }
    state.voiceRequestId?.let { id -> LaunchedEffect(id) { onVoiceRequest(id, field.text.isEmpty()) } }
    val voiceBar = state.voiceBar
    if (voiceBar != null) {
        VoiceBar(
            bar = voiceBar,
            onDiscard = { onIntent(ChatContract.Intent.DiscardVoice) },
            onSend = { onIntent(ChatContract.Intent.SendVoice) },
            modifier = modifier,
        )
        return
    }
    val bundle = state.activeBundle
    val progress = state.bundleProgress
    if (state.bundlePanelVisible && bundle != null && progress != null) {
        QuestionBundlePanel(
            questions = bundle.questions,
            progress = progress,
            readOnly = state.bundleReadOnly,
            onIntent = onIntent,
            onDone = { onIntent(ChatContract.Intent.SubmitBundle) },
            modifier = modifier,
        )
        return
    }
    ChatInputBar(
        field = field,
        onFieldChange = { field = it },
        onSend = { onIntent(ChatContract.Intent.SendTurn(it, taskIds = state.inputChipIds)) },
        placeholder = placeholderFor(state),
        taskChips = state.inputChipTitles,
        onRemoveChip = { index -> state.inputChipIds.getOrNull(index)?.let { onIntent(ChatContract.Intent.RemoveChip(it)) } },
        modifier = modifier,
        // AI 답을 기다리는 동안은 전송이 무시되므로 말한 내용을 잃지 않게 막는다.
        emptyAction = if (state.voiceAvailable) {
            {
                UntangleIconButton(
                    icon = UntangleIcons.Mic,
                    onClick = onMicClick,
                    contentDescription = stringResource(R.string.chat_voice_cd_start),
                    style = UntangleIconButtonStyle.Neutral,
                    size = UntangleTheme.dimens.space10,
                    enabled = !state.loading,
                )
            }
        } else {
            null
        },
    )
}

/** Figma Bar/Voice `2244:54787` — 듣는 동안 입력바 자리에 보인다. */
@Composable
private fun VoiceBar(
    bar: VoiceBarUiState,
    onDiscard: () -> Unit,
    onSend: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(UntangleTheme.dimens.space7)
    Column(
        verticalArrangement = Arrangement.spacedBy(UntangleTheme.dimens.space1),
        modifier = modifier
            .clip(shape)
            .background(UntangleTheme.colors.background.basic)
            .border(UntangleTheme.dimens.hairline, UntangleTheme.colors.primary.light, shape)
            .padding(
                start = UntangleTheme.dimens.space5,
                end = UntangleTheme.dimens.space2,
                top = 14.dp,
                bottom = UntangleTheme.dimens.space2,
            ),
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(UntangleTheme.dimens.space3),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(end = UntangleTheme.dimens.space3),
        ) {
            Text(
                text = "%d:%02d".format(appLocale(), bar.elapsedSeconds / 60, bar.elapsedSeconds % 60),
                style = UntangleTheme.typography.body4,
                color = UntangleTheme.colors.label.normal,
            )
            VoiceLevels(levels = bar.levels, modifier = Modifier.weight(1f))
        }
        bar.transcript?.let {
            Text(
                text = it,
                style = UntangleTheme.typography.body3,
                color = UntangleTheme.colors.label.normal,
                maxLines = 4,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(end = UntangleTheme.dimens.space3),
            )
        }
        Row(
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth(),
        ) {
            UntangleDeleteButton(
                onClick = onDiscard,
                contentDescription = stringResource(R.string.chat_voice_cd_discard),
            )
            UntangleIconButton(
                icon = UntangleIcons.Send,
                onClick = onSend,
                contentDescription = stringResource(R.string.chat_cd_send),
                style = UntangleIconButtonStyle.Solid,
                size = UntangleTheme.dimens.space10,
            )
        }
    }
}

/** 들은 칸은 소리 크기만큼 높은 막대, 남은 칸은 점이다. */
@Composable
private fun VoiceLevels(levels: List<Float>, modifier: Modifier = Modifier) {
    val bar = UntangleTheme.colors.label.normal
    val dot = UntangleTheme.colors.label.assistive
    val barShape = RoundedCornerShape(1.dp)
    Row(
        horizontalArrangement = Arrangement.spacedBy(3.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .height(UntangleTheme.dimens.space5)
            .clipToBounds(),
    ) {
        repeat(VOICE_LEVEL_SLOTS) { index ->
            val level = levels.getOrNull(index)
            Box(
                Modifier
                    .width(2.dp)
                    .height(if (level == null) 2.dp else 4.dp + 16.dp * level)
                    .background(if (level == null) dot else bar, barShape),
            )
        }
    }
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
        state.inputChipIds.isNotEmpty() -> R.string.chat_input_placeholder_task_chips
        state.sessionHistory.history.lastOrNull { it is MessageUiState.Ai || it is MessageUiState.User }
            .let { it is MessageUiState.Ai && it.id == DUMP_INTRO_ID } ->
            R.string.chat_input_placeholder_dump
        else -> R.string.chat_input_placeholder_default
    },
)
