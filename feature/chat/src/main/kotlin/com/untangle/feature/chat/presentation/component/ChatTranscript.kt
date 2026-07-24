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
import androidx.compose.ui.unit.dp
import com.untangle.core.designsystem.component.TangleFace
import com.untangle.core.designsystem.component.UntangleChip
import com.untangle.core.designsystem.component.UntangleChipStyle
import com.untangle.core.designsystem.component.UntangleLoadingDots
import com.untangle.core.designsystem.component.pressScaleClickable
import com.untangle.core.designsystem.icon.UntangleIcons
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.feature.chat.presentation.ChatContract
import com.untangle.feature.chat.presentation.ChatMessage
import com.untangle.feature.chat.presentation.ChatMode
import com.untangle.feature.chat.presentation.chipLabel
import com.untangle.feature.chat.presentation.displayText

/* --------------------------------------------------------------------------------------
 * Transcript dispatch — routes each [ChatMessage] to its matching composable. Visible list =
 * append-only history + live segment; rich result markers render in ChatConfirmation.kt.
 * ------------------------------------------------------------------------------------ */

// Figma Chat/Basic `112:993` · Chat/User `118:1544`. 10.dp = `shapes.sm`의 per-corner 적용 —
// 테마에 비대칭 shape 토큰 슬롯이 없어서지, ad-hoc radius가 아니다.
private val AiBubbleShape: Shape =
    RoundedCornerShape(topStart = 0.dp, topEnd = 10.dp, bottomEnd = 10.dp, bottomStart = 10.dp)
private val UserBubbleShape: Shape =
    RoundedCornerShape(topStart = 10.dp, topEnd = 10.dp, bottomEnd = 0.dp, bottomStart = 10.dp)

/** Max width a chat bubble occupies (Figma Chat/Basic·Chat/User `max-w-[267px]`). */
private val BubbleMaxWidth = 267.dp

@Composable
internal fun ChatMessageItem(
    message: ChatMessage,
    state: ChatContract.State,
    onIntent: (ChatContract.Intent) -> Unit,
) {
    when (message) {
        // 인사 버블(GREETING_IDS)만 렌더 시점에 이름 치환 — 히스토리 시드는 그대로(displayText()).
        is ChatMessage.Ai -> AiMessage(message.displayText(state.userName))
        is ChatMessage.User -> UserMessage(message.text)
        ChatMessage.Typing -> TypingIndicator()
        ChatMessage.Confirmation -> ConfirmationList(state = state, onIntent = onIntent)
        ChatMessage.WhatNowPick -> WhatNowPickCard(state = state, onIntent = onIntent)
        is ChatMessage.ModeSwitch -> ModeSwitchRow(message.label)
        ChatMessage.ModeChips -> AiAttachmentRow { ModeChipsRow(onIntent) }
        is ChatMessage.EntryChips -> AiAttachmentRow { EntryChipsRow(message.canSplit, onIntent) }
        ChatMessage.SplitOptions -> SplitOptionsRow(state = state, onIntent = onIntent)
        is ChatMessage.Feedback -> FeedbackRow(id = message.id, state = state, onIntent = onIntent)
        ChatMessage.SplitPick -> SplitPickCard(state = state, onIntent = onIntent)
        ChatMessage.HomeCta -> HomeCtaButton(onIntent = onIntent)
    }
}

/** Split question-turn reply chips — 탭하면 칩 라벨 그대로 전송해 decompose를 잇는다(자유 입력도 가능). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SplitOptionsRow(
    state: ChatContract.State,
    onIntent: (ChatContract.Intent) -> Unit,
) {
    AiAttachmentRow {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            state.splitOptions.forEach { option ->
                UntangleChip(
                    text = option,
                    onClick = { onIntent(ChatContract.Intent.Send(option)) },
                    style = UntangleChipStyle.Neutral,
                )
            }
        }
    }
}

/* --------------------------------------------------------------------------------------
 * AI avatar + row scaffold (Figma `118:1446` — 탱글 아바타 to the left of every AI bubble)
 * ------------------------------------------------------------------------------------ */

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

/** AI attachment row — avatar-width indent·아바타 중복 없음: 직전 AI 버블과 한 턴으로 읽히게. */
@Composable
internal fun AiAttachmentRow(content: @Composable () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // 40dp avatar + 8dp Row spacing = the same left inset as an AI bubble.
        Box(Modifier.size(40.dp))
        Box(Modifier.weight(1f)) { content() }
    }
}

/* --------------------------------------------------------------------------------------
 * Mode chips — the greeting picker and the post-save "더 필요한 일" re-picker (Figma `112:759`)
 * ------------------------------------------------------------------------------------ */

// 4모드 칩 렌더러 — 새 대화에 시드되지 않지만 렌더러는 남는다: QuickAdd/WhatNow 저장 후 분기가
// 참조하고, 프로세스 데스로 복원되는 옛 히스토리 JSON에 마커가 들어 있을 수 있다.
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

/** 재방문 진입 2칩 — [쏟아내기]는 항상, [쪼개기]는 쪼갤 미완료 할 일이 있을 때만([canSplit]). */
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

/* --------------------------------------------------------------------------------------
 * Bubbles (Figma Chat/Basic `112:993` — white speech bubble · Chat/User `118:1544` — violet)
 * ------------------------------------------------------------------------------------ */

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

// 👍/👎 feedback row. 👎의 완료 표시(reportedIds)는 **서버가 접수한 신고**만 — bold는 완료 마커지
// disabled가 아니라 재신고 탭은 계속 모달을 열고, a11y 라벨만 함께 바뀐다.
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
                contentDescription = "도움이 됐어요",
                tint = if (thumbedUp) colors.label.strong else colors.label.assistive,
                modifier = Modifier
                    .size(16.dp)
                    .pressScaleClickable(onClick = { onIntent(ChatContract.Intent.ThumbsUp(id)) }),
            )
            Icon(
                imageVector = if (reported) UntangleIcons.ThumbsDownBold else UntangleIcons.ThumbsDown,
                contentDescription = if (reported) "신고 접수됨" else "응답 신고하기",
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

/* --------------------------------------------------------------------------------------
 * Typing indicator — avatar + animated loading dots inside an AI bubble surface
 * ------------------------------------------------------------------------------------ */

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

/* --------------------------------------------------------------------------------------
 * "✨ {label} 모드 전환" label — shown right after a mode chip is picked (Figma 189:13470)
 * ------------------------------------------------------------------------------------ */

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
            text = "$label 모드 전환",
            style = UntangleTheme.typography.subtitle2,
            color = colors.primary.normal,
        )
    }
}
