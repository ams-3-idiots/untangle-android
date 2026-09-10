package com.untangle.feature.chat.presentation.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.untangle.core.designsystem.component.TangleFace
import com.untangle.core.designsystem.component.UntangleChip
import com.untangle.core.designsystem.component.UntangleChipStyle
import com.untangle.core.designsystem.component.UntangleLoadingDots
import com.untangle.core.designsystem.component.pressScaleClickable
import com.untangle.core.designsystem.icon.UntangleIcons
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.feature.chat.R
import com.untangle.feature.chat.presentation.ChatContract
import com.untangle.feature.chat.presentation.ChatMessage
import com.untangle.feature.chat.presentation.ChatMode
import com.untangle.feature.chat.presentation.chipLabel
import com.untangle.feature.chat.presentation.displayText

// 10.dp = `shapes.sm`의 per-corner 적용 — 테마에 비대칭 shape 토큰 슬롯이 없어서지 ad-hoc radius가 아니다.
private val AiBubbleShape: Shape =
    RoundedCornerShape(topStart = 0.dp, topEnd = 10.dp, bottomEnd = 10.dp, bottomStart = 10.dp)
private val UserBubbleShape: Shape =
    RoundedCornerShape(topStart = 10.dp, topEnd = 10.dp, bottomEnd = 0.dp, bottomStart = 10.dp)

private val BubbleMaxWidth = 267.dp

@Composable
internal fun ChatMessageItem(
    message: ChatMessage,
    state: ChatContract.State,
    onIntent: (ChatContract.Intent) -> Unit,
) {
    when (message) {
        is ChatMessage.Ai -> AiMessage(message.displayText(state.userName))
        is ChatMessage.User -> UserMessage(message.text)
        ChatMessage.Typing -> TypingIndicator()
        ChatMessage.Confirmation -> ConfirmationList(state = state, onIntent = onIntent)
        ChatMessage.WhatNowPick -> WhatNowPickCard(state = state, onIntent = onIntent)
        is ChatMessage.ModeSwitch -> ModeSwitchRow(message.label)
        ChatMessage.ModeChips -> AiAttachmentRow { ModeChipsRow(onIntent) }
        is ChatMessage.EntryChips -> AiAttachmentRow { EntryChipsRow(message.canSplit, onIntent) }
        is ChatMessage.Feedback -> FeedbackRow(id = message.id, state = state, onIntent = onIntent)
        ChatMessage.SplitPick -> SplitPickCard(state = state, onIntent = onIntent)
        ChatMessage.HomeCta -> HomeCtaButton(onIntent = onIntent)
        // TODO(#346 S2): 카드 2종·시스템 라인 렌더.
        is ChatMessage.DumpCard -> Unit
        is ChatMessage.SplitCard -> Unit
        is ChatMessage.System -> Unit
    }
}

@Composable
private fun TangleAvatar() {
    TangleFace(
        eyesUp = false,
        modifier = Modifier.clip(CircleShape),
        size = 40.dp,
    )
}

@Composable
internal fun AiRow(content: @Composable () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.Top,
    ) {
        TangleAvatar()
        content()
    }
}

@Composable
internal fun AiAttachmentRow(content: @Composable () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // 아바타 40dp + Row spacing 8dp = AI 버블과 같은 좌측 들여쓰기(아바타 폭이 바뀌면 동반 수정).
        Box(Modifier.size(40.dp))
        Box(Modifier.weight(1f)) { content() }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ModeChipsRow(onIntent: (ChatContract.Intent) -> Unit) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        ModeChip(UntangleIcons.Plus, ChatMode.QuickAdd, onIntent)
        ModeChip(UntangleIcons.Message, ChatMode.BrainDump, onIntent)
        ModeChip(UntangleIcons.Target, ChatMode.WhatNow, onIntent)
        ModeChip(UntangleIcons.Scissors, ChatMode.Split, onIntent)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EntryChipsRow(
    canSplit: Boolean,
    onIntent: (ChatContract.Intent) -> Unit,
) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        ModeChip(UntangleIcons.Message, ChatMode.BrainDump, onIntent)
        if (canSplit) ModeChip(UntangleIcons.Scissors, ChatMode.Split, onIntent)
    }
}

@Composable
private fun ModeChip(
    icon: ImageVector,
    target: ChatMode,
    onIntent: (ChatContract.Intent) -> Unit,
) {
    UntangleChip(
        text = target.chipLabel(),
        onClick = { onIntent(ChatContract.Intent.SelectMode(target)) },
        style = UntangleChipStyle.Neutral,
        leadingIcon = icon,
    )
}

@Composable
private fun AiBubble(text: String) {
    val colors = UntangleTheme.colors
    Box(
        modifier = Modifier
            .widthIn(max = BubbleMaxWidth)
            .clip(AiBubbleShape)
            .background(colors.background.basic)
            .padding(12.dp),
    ) {
        Text(text = text, style = UntangleTheme.typography.body4, color = colors.label.neutral)
    }
}

@Composable
internal fun AiMessage(text: String) {
    AiRow { AiBubble(text) }
}

// bold는 완료 마커지 disabled가 아니다 — 재신고 탭은 계속 모달을 열고 a11y 라벨만 바뀐다.
@Composable
private fun FeedbackRow(
    id: String,
    state: ChatContract.State,
    onIntent: (ChatContract.Intent) -> Unit,
) {
    val colors = UntangleTheme.colors
    val thumbedUp = id in state.thumbsUpIds
    val reported = id in state.reportedIds
    AiAttachmentRow {
        Row(horizontalArrangement = Arrangement.spacedBy(UntangleTheme.dimens.space2)) {
            Icon(
                imageVector = if (thumbedUp) UntangleIcons.ThumbsUpBold else UntangleIcons.ThumbsUp,
                contentDescription = stringResource(R.string.chat_feedback_cd_thumbs_up),
                tint = if (thumbedUp) colors.label.strong else colors.label.assistive,
                modifier = Modifier
                    .size(16.dp)
                    .pressScaleClickable(onClick = { onIntent(ChatContract.Intent.ThumbsUp(id)) }),
            )
            Icon(
                imageVector = if (reported) UntangleIcons.ThumbsDownBold else UntangleIcons.ThumbsDown,
                contentDescription = if (reported) {
                    stringResource(R.string.chat_feedback_cd_reported)
                } else {
                    stringResource(R.string.chat_report_sheet_title)
                },
                tint = if (reported) colors.label.strong else colors.label.assistive,
                modifier = Modifier
                    .size(16.dp)
                    .pressScaleClickable(onClick = { onIntent(ChatContract.Intent.ReportMessage(id)) }),
            )
        }
    }
}

@Composable
internal fun UserMessage(text: String) {
    val colors = UntangleTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.End,
    ) {
        Box(
            modifier = Modifier
                .widthIn(max = BubbleMaxWidth)
                .clip(UserBubbleShape)
                .background(colors.primary.normal)
                .padding(12.dp),
        ) {
            Text(text = text, style = UntangleTheme.typography.body4, color = colors.staticWhite)
        }
    }
}

@Composable
internal fun TypingIndicator() {
    val colors = UntangleTheme.colors
    AiRow {
        Box(
            modifier = Modifier
                .clip(AiBubbleShape)
                .background(colors.background.basic)
                .padding(horizontal = 14.dp, vertical = 16.dp),
        ) {
            UntangleLoadingDots()
        }
    }
}

@Composable
private fun ModeSwitchRow(label: String) {
    val colors = UntangleTheme.colors
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(
            imageVector = UntangleIcons.Star,
            contentDescription = null,
            tint = colors.primary.normal,
            modifier = Modifier.size(16.dp),
        )
        Text(
            text = stringResource(R.string.chat_mode_switch_label, label),
            style = UntangleTheme.typography.subtitle2,
            color = colors.primary.normal,
        )
    }
}
