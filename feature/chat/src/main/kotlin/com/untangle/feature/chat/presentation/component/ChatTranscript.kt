package com.untangle.feature.chat.presentation.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material.icons.outlined.ThumbDown
import androidx.compose.material.icons.outlined.ThumbUp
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
import com.untangle.core.designsystem.component.UntangleIconButton
import com.untangle.core.designsystem.component.UntangleIconButtonStyle
import com.untangle.core.designsystem.component.UntangleLoadingDots
import com.untangle.core.designsystem.icon.UntangleIcons
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.feature.chat.presentation.ChatContract
import com.untangle.feature.chat.presentation.ChatMessage
import com.untangle.feature.chat.presentation.ChatMode
import com.untangle.feature.chat.presentation.chipLabel

/* --------------------------------------------------------------------------------------
 * Transcript dispatch — routes each derived [ChatMessage] to its matching composable
 * (presentation/component, TEA-296 · #75). The rich result markers ([ChatMessage.Confirmation]/
 * [ChatMessage.SplitPicker]/[ChatMessage.WhatNowPick]) render their cards in ChatConfirmation.kt.
 *
 * Every AI turn is a [TangleAvatar] (마스코트, core:designsystem [TangleFace]) + a left bubble
 * ([AiRow], #100). The first turn is the [GreetingTurn]: the greeting bubble followed by the four
 * inline mode chips (Figma `112:759`/`118:1446`). Speech-bubble corners follow the Figma Chat/Basic
 * (AI) / Chat/User components — 10dp on all corners except the one nearest the sender (sharp tail).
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
        is ChatMessage.Ai -> AiMessage(
            text = message.text,
            thumbedUp = message.id in state.thumbsUpIds,
            onThumbsUp = { onIntent(ChatContract.Intent.ThumbsUp(message.id)) },
            onReport = { onIntent(ChatContract.Intent.ReportMessage(message.id)) },
        )
        is ChatMessage.User -> UserMessage(message.text)
        ChatMessage.Typing -> TypingIndicator()
        ChatMessage.Confirmation -> ConfirmationList(state = state, onIntent = onIntent)
        ChatMessage.SplitPicker -> SplitTargetPicker(state = state, onIntent = onIntent)
        ChatMessage.WhatNowPick -> WhatNowPickCard(state = state, onIntent = onIntent)
        is ChatMessage.ModeSwitch -> ModeSwitchRow(message.label)
    }
}

/* --------------------------------------------------------------------------------------
 * AI avatar + row scaffold (Figma `118:1446` — 탱글 아바타 to the left of every AI bubble, #100)
 * ------------------------------------------------------------------------------------ */

/** 탱글 mascot avatar rendered to the left of every AI turn (periwinkle circle with eyes). */
@Composable
private fun TangleAvatar() {
    TangleFace(
        eyesUp = true,
        modifier = Modifier.clip(CircleShape),
        size = 40.dp,
    )
}

/** One AI turn: the avatar on the left, then the bubble (or greeting + chips) content column. */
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
 * An AI **attachment** row (result cards) — aligned under the AI bubble (avatar-width start indent)
 * without a duplicate avatar, so the preceding AI text bubble + this card read as one AI turn.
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
 * Greeting turn — the first AI turn: greeting bubble + inline mode chips (Figma `112:759`, #100)
 * ------------------------------------------------------------------------------------ */

/**
 * The conversation's first AI turn: the greeting bubble with an avatar, then the four mode chips
 * inline underneath (§0.2 진입 시 인사 + 칩 4개). Always visible as the transcript's leading item; the
 * chip matching the active [ChatContract.State.mode] takes the Primary (violet) look. Greeting copy
 * per the Figma 정본 Chat/Basic default ("안녕하세요! AI 어시스턴트 탱글이에요 …").
 */
@Composable
internal fun GreetingTurn(
    state: ChatContract.State,
    onIntent: (ChatContract.Intent) -> Unit,
) {
    AiRow {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            AiBubble(
                text = "안녕하세요! AI 어시스턴트 탱글이에요\n" +
                    "생각나는 할 일을 말씀해주시면 바로 실행 가능한 할 일로 정리해드릴게요.\n" +
                    "어떤 것부터 해야 할지 함께 정리해볼까요?",
            )
            ModeChipsRow(mode = state.mode, onIntent = onIntent)
        }
    }
}

/** The four inline mode chips; the active mode's chip is Primary (violet), the rest Neutral. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ModeChipsRow(mode: ChatMode, onIntent: (ChatContract.Intent) -> Unit) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        ModeChip(UntangleIcons.Plus, ChatMode.QuickAdd, mode, onIntent)
        ModeChip(UntangleIcons.Message, ChatMode.BrainDump, mode, onIntent)
        ModeChip(UntangleIcons.Target, ChatMode.WhatNow, mode, onIntent)
        ModeChip(UntangleIcons.Scissors, ChatMode.Split, mode, onIntent)
    }
}

@Composable
private fun ModeChip(
    icon: ImageVector,
    target: ChatMode,
    current: ChatMode,
    onIntent: (ChatContract.Intent) -> Unit,
) {
    UntangleChip(
        text = target.chipLabel(),
        onClick = { onIntent(ChatContract.Intent.SelectMode(target)) },
        style = if (current == target) UntangleChipStyle.Primary else UntangleChipStyle.Neutral,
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

/**
 * AI co-planner turn: the 탱글 avatar + a left white speech bubble (Figma `112:993`, #100) with a
 * 👍/👎 feedback action row underneath the bubble [#91]. 👍 toggles a thumbs-up visual ([thumbedUp]
 * → filled glyph) and 👎 opens the report modal; both are small `Plain` [UntangleIconButton]s
 * (neutral tint, no raw colors), carrying the message id from the caller ([onThumbsUp]/[onReport]).
 */
@Composable
internal fun AiMessage(
    text: String,
    thumbedUp: Boolean,
    onThumbsUp: () -> Unit,
    onReport: () -> Unit,
) {
    AiRow {
        Column(verticalArrangement = Arrangement.spacedBy(UntangleTheme.dimens.space1)) {
            AiBubble(text)
            Row(horizontalArrangement = Arrangement.spacedBy(UntangleTheme.dimens.space1)) {
                UntangleIconButton(
                    icon = if (thumbedUp) Icons.Filled.ThumbUp else Icons.Outlined.ThumbUp,
                    onClick = onThumbsUp,
                    contentDescription = "도움이 됐어요",
                    style = UntangleIconButtonStyle.Plain,
                    size = 32.dp,
                )
                UntangleIconButton(
                    icon = Icons.Outlined.ThumbDown,
                    onClick = onReport,
                    contentDescription = "응답 신고하기",
                    style = UntangleIconButtonStyle.Plain,
                    size = 32.dp,
                )
            }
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
