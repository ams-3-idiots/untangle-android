package com.untangle.feature.chat.presentation.component

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.untangle.core.designsystem.component.TangleFace
import com.untangle.core.designsystem.component.UntangleChip
import com.untangle.core.designsystem.component.UntangleChipStyle
import com.untangle.core.designsystem.component.UntangleLoadingDots
import com.untangle.core.designsystem.component.pressScaleClickable
import com.untangle.core.designsystem.icon.UntangleIcons
import com.untangle.core.designsystem.theme.LocalUntangleColors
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

internal val BubbleMaxWidth = 267.dp

/**
 * @param previous 바로 앞 턴 — 연속 AI 발화를 아바타 하나 아래로 묶는 판정에만 쓴다.
 * @param turnId 카드가 속한 턴의 결과 버블 id. non-null이면 카드 아래 👍/신고 행이 붙는다.
 * @param editingSubtaskId 인라인 수정 중인 하위 단계. 카드 바깥(입력바·IME 스크롤)이 함께 읽어야 해
 *   카드가 아니라 화면이 든다.
 */
@Composable
internal fun ChatMessageItem(
    message: ChatMessage,
    previous: ChatMessage?,
    turnId: String?,
    state: ChatContract.State,
    onIntent: (ChatContract.Intent) -> Unit,
    editingSubtaskId: String? = null,
    onEditingSubtaskChange: (String?) -> Unit = {},
) {
    when (message) {
        is ChatMessage.Ai ->
            AiMessage(message.displayText(state.userName), showAvatar = previous !is ChatMessage.Ai)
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
        is ChatMessage.DumpCard -> CardTurn(turnId, state, onIntent) {
            DumpCardView(
                card = message,
                onToggle = { taskId ->
                    onIntent(ChatContract.Intent.ToggleDumpItem(message.id, taskId))
                },
                onSave = { onIntent(ChatContract.Intent.SaveDumpCard(message.id)) },
            )
        }
        is ChatMessage.SplitCard -> CardTurn(turnId, state, onIntent) {
            SplitCardView(
                card = message,
                editingSubtaskId = editingSubtaskId,
                onStartEdit = onEditingSubtaskChange,
                onRegenerate = { onIntent(ChatContract.Intent.RegenerateSplit(message.id)) },
                onEditSubtask = { taskId, title ->
                    onIntent(ChatContract.Intent.EditSubtask(taskId, title))
                },
            )
        }
        is ChatMessage.System -> SystemLine(message.text)
    }
}

/**
 * 카드 + 그 턴의 👍/신고 — 카드는 tasks 턴의 답이라 피드백이 붙는 유일한 자리다(결정 11).
 * 카드는 AI 말풍선과 같은 들여쓰기·같은 최대 폭으로 선다(정본 T1·T4 — 한 턴의 답이라 버블에 딸린다).
 */
@Composable
private fun CardTurn(
    turnId: String?,
    state: ChatContract.State,
    onIntent: (ChatContract.Intent) -> Unit,
    card: @Composable () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(UntangleTheme.dimens.space2)) {
        AiAttachmentRow { Box(modifier = Modifier.widthIn(max = BubbleMaxWidth)) { card() } }
        if (turnId != null) FeedbackRow(id = turnId, state = state, onIntent = onIntent)
    }
}

/** 중앙 시스템 라인 — AI 발화가 아니라 아바타도 👍/신고도 붙지 않는다. */
@Composable
private fun SystemLine(text: String) {
    Text(
        text = text,
        style = UntangleTheme.typography.caption2,
        color = UntangleTheme.colors.label.alternative,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth(),
    )
}

/**
 * 인사 아래 진입 칩 2개(디자인 Chip/Quick-Int) — [쪼개기]는 쪼갤 것이 있을 때만.
 *
 * 보라 라벨은 `label.neutral` 슬롯을 이 서브트리에서만 바꿔 얻는다. `UntangleChip`이 라벨 색
 * 파라미터를 갖지 않고, 아톰 시그니처 변경은 전 피처 소비처를 건드리기 때문이다
 * (`UntangleDialog(destructive)`가 쓰는 것과 같은 수법).
 */
@Composable
internal fun ChatEntryChips(
    state: ChatContract.State,
    onIntent: (ChatContract.Intent) -> Unit,
) {
    val colors = UntangleTheme.colors
    AiAttachmentRow {
        Row(horizontalArrangement = Arrangement.spacedBy(UntangleTheme.dimens.space2)) {
            UntangleChip(
                text = stringResource(R.string.chat_chip_dump),
                onClick = { onIntent(ChatContract.Intent.TapDumpChip()) },
                style = UntangleChipStyle.Neutral,
                leadingIcon = UntangleIcons.Message,
            )
            if (state.splitChipVisible) {
                CompositionLocalProvider(
                    LocalUntangleColors provides
                        colors.copy(label = colors.label.copy(neutral = colors.primary.normal)),
                ) {
                    UntangleChip(
                        text = stringResource(R.string.chat_chip_split),
                        onClick = { onIntent(ChatContract.Intent.TapSplitChip) },
                        style = UntangleChipStyle.Neutral,
                        leadingIcon = UntangleIcons.Scissors,
                    )
                }
            }
        }
    }
}

/** 전폭 선택 pill 목록(디자인 Chip/Choice) — 쪼개기 후보·서버 선택지가 공유한다. */
@Composable
internal fun ChoicePillList(
    labels: List<String>,
    onSelect: (String) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(UntangleTheme.dimens.space3)) {
        labels.forEach { label ->
            key(label) { ChoicePill(label = label, onClick = { onSelect(label) }) }
        }
    }
}

/**
 * 탭 = 즉시 전송이라 pressed 하이라이트는 순간 피드백일 뿐 선택 상태가 아니다.
 * 높이는 최소값이라 긴 제목이 잘리지 않고 두 줄로 늘어난다.
 */
@Composable
internal fun ChoicePill(
    label: String,
    onClick: () -> Unit,
) {
    val colors = UntangleTheme.colors
    val shape = UntangleTheme.shapes.pill
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    Box(
        contentAlignment = Alignment.CenterStart,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clip(shape)
            .background(if (pressed) colors.background.lightViolet else colors.background.basic)
            .border(
                width = UntangleTheme.dimens.hairline,
                color = if (pressed) colors.primary.normal else colors.primary.light,
                shape = shape,
            )
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            )
            .padding(horizontal = UntangleTheme.dimens.gutter, vertical = 18.dp),
    ) {
        Text(
            text = label,
            style = UntangleTheme.typography.label1,
            color = colors.label.strong,
        )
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
internal fun AiRow(showAvatar: Boolean = true, content: @Composable () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.Top,
    ) {
        // 아바타를 뺄 때도 자리는 남긴다 — 묶인 버블의 좌측 정렬이 첫 버블과 어긋나면 안 된다.
        if (showAvatar) TangleAvatar() else Box(Modifier.size(40.dp))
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
internal fun AiMessage(text: String, showAvatar: Boolean = true) {
    AiRow(showAvatar = showAvatar) { AiBubble(text) }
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
