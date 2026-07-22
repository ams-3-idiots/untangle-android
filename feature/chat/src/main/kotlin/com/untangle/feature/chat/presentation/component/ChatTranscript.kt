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
 * Transcript dispatch — routes each [ChatMessage] to its matching composable (presentation/component,
 * TEA-296 · #75). The visible list is the append-only history + the live segment (#9); the greeting
 * turn is now just the leading history items ([ChatMessage.Ai] greeting + [ChatMessage.ModeChips]).
 * The rich result markers render their cards in ChatConfirmation.kt.
 *
 * Every AI turn is a [TangleAvatar] (마스코트, core:designsystem [TangleFace]) + a left bubble
 * ([AiRow], #100). Speech-bubble corners follow the Figma Chat/Basic (AI) / Chat/User components —
 * 10dp on all corners except the one nearest the sender (sharp tail).
 * ------------------------------------------------------------------------------------ */

/**
 * Speech-bubble corner shapes (Figma Chat/Basic `112:993` & Chat/User `118:1544`): the corner
 * nearest the sender is sharp (the tail) and the other three are 10dp — the `shapes.sm` radius,
 * but asymmetric, for which the theme has no single token slot. The 10.dp literal here is that
 * `sm` value applied per-corner (a design-mandated asymmetric shape, not an ad-hoc radius).
 */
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
        // 인사 버블(일반 GREETING_ID + 온보딩 ONB_GREETING_ID = GREETING_IDS)만 렌더 시점에 저장된
        // 이름으로 카피를 치환한다 (#129 개인화 · #131 후속 온보딩 포함 — 히스토리 시드는 그대로,
        // displayText()/greetingText() 참조).
        is ChatMessage.Ai -> AiMessage(message.displayText(state.userName))
        is ChatMessage.User -> UserMessage(message.text)
        ChatMessage.Typing -> TypingIndicator()
        ChatMessage.Confirmation -> ConfirmationList(state = state, onIntent = onIntent)
        ChatMessage.WhatNowPick -> WhatNowPickCard(state = state, onIntent = onIntent)
        is ChatMessage.ModeSwitch -> ModeSwitchRow(message.label)
        ChatMessage.ModeChips -> AiAttachmentRow { ModeChipsRow(onIntent) }
        // #148 — 재방문 진입 2칩(4모드 picker 대체).
        is ChatMessage.EntryChips -> AiAttachmentRow { EntryChipsRow(message.canSplit, onIntent) }
        ChatMessage.SplitOptions -> SplitOptionsRow(state = state, onIntent = onIntent)
        is ChatMessage.Feedback -> FeedbackRow(id = message.id, state = state, onIntent = onIntent)
        // #131 — BD 저장 후 쪼개기 선택 카드 / 온보딩 완주 [홈으로 가기] CTA (ChatConfirmation.kt).
        ChatMessage.SplitPick -> SplitPickCard(state = state, onIntent = onIntent)
        ChatMessage.HomeCta -> HomeCtaButton(onIntent = onIntent)
    }
}

/**
 * Split **question-turn** reply chips (#120, [ChatMessage.SplitOptions]) — the AI asked a clarifying
 * question, so its [ChatContract.State.splitOptions] render as an [AiAttachmentRow] of tappable
 * chips; picking one continues the decompose (sent as the chip's label). Free text via the input bar
 * is always available too.
 */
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
 * AI avatar + row scaffold (Figma `118:1446` — 탱글 아바타 to the left of every AI bubble, #100)
 * ------------------------------------------------------------------------------------ */

/** 탱글 mascot avatar rendered to the left of every AI turn (periwinkle circle with eyes). */
@Composable
private fun TangleAvatar() {
    TangleFace(
        eyesUp = false,
        modifier = Modifier.clip(CircleShape),
        size = 40.dp,
    )
}

/** One AI turn: the avatar on the left, then the bubble (or attachment) content column. */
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

/**
 * An AI **attachment** row (result cards, mode chips, feedback) — aligned under the AI bubble
 * (avatar-width start indent) without a duplicate avatar, so the preceding AI text bubble + this
 * attachment read as one AI turn.
 */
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
 * Mode chips — the greeting picker and the post-save "더 필요한 일" re-picker (Figma `112:759`, #6/#9)
 * ------------------------------------------------------------------------------------ */

/**
 * The four mode chips ([ChatMessage.ModeChips] renderer). All Neutral — the chips are a static picker
 * (no active highlight) whether at the greeting or frozen into history after a save. Tapping one
 * selects that mode (§0.2), which freezes the current segment and starts the mode below it (#9).
 *
 * **진입점 은퇴 (#148)** — 새 대화에 이 마커는 더 이상 시드되지 않는다(재방문은
 * [ChatMessage.EntryChips] 2칩). 도달 불가가 된 QuickAdd/WhatNow 저장 후 분기와 옛 히스토리 복원을
 * 위해 렌더러는 남겨 둔다.
 */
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

/**
 * 재방문 진입 칩 ([ChatMessage.EntryChips] renderer, #148) — 오늘 할 일이 1~2개 남았을 때 안내 버블
 * 아래에 붙는 **2개짜리** 선택지. 4모드 picker와 달리 지금 상황에서 말이 되는 것만 남긴다:
 * [쏟아내기]는 항상, [쪼개기]는 쪼갤 대상(미완료 할 일)이 있을 때만([canSplit]).
 */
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

/** The shared AI speech bubble surface (white, sharp top-start, body4 neutral text). */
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

/** AI co-planner turn: the 탱글 avatar + a left white speech bubble (Figma `112:993`, #100). */
@Composable
internal fun AiMessage(text: String) {
    AiRow { AiBubble(text) }
}

/**
 * 👍/👎 feedback row (#4) — an [AiAttachmentRow] under the result AI bubble with the designer thumbs
 * glyphs (16dp). Both thumbs share one state language (#134): **inactive** = the regular outline
 * glyph tinted `label.assistive`; **active/완료** = the bold weight variant
 * (`UntangleIcons.ThumbsUpBold`/`ThumbsDownBold`, strokeWidth 2.6) tinted `label.strong` (검정 bold).
 *
 * 👍 toggles [ChatContract.State.thumbsUpIds]; 👎 opens the report modal and, once a report has been
 * **accepted by the server**, its id sits in [ChatContract.State.reportedIds] so the row reads as
 * 신고 접수됨. Reporting again stays allowed (the tap still opens the modal) — the bold glyph is a
 * completion marker, not a disabled state — so the a11y label switches with it.
 */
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

/** User bubble: right-aligned violet (`primary.normal`) bubble with white text (Figma `118:1544`). */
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
