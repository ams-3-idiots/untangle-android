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
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.untangle.core.designsystem.component.TangleFace
import com.untangle.core.designsystem.component.UntangleChip
import com.untangle.core.designsystem.component.UntangleChipStyle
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
 * [ChatMessage.WhatNowPick]) render the confirmation UI in ChatConfirmation.kt.
 *
 * Every AI turn is a [TangleAvatar] (마스코트, core:designsystem [TangleFace]) + a left bubble
 * ([AiRow], #100). The first turn of every conversation is the [GreetingTurn]: the greeting
 * bubble followed by the four inline mode chips, rendered by `ChatScreen` as the leading item
 * of the transcript so 인사말 = the first AI turn (Figma `118:1446`/`112:759`, #100).
 * ------------------------------------------------------------------------------------ */

@Composable
internal fun ChatMessageItem(
    message: ChatMessage,
    state: ChatContract.State,
    onIntent: (ChatContract.Intent) -> Unit,
) {
    when (message) {
        is ChatMessage.Ai -> AiMessage(message.text)
        is ChatMessage.User -> UserMessage(message.text)
        ChatMessage.Typing -> TypingIndicator()
        ChatMessage.ProcessingBadge -> ProcessingBadgeRow()
        ChatMessage.Confirmation -> ConfirmationList(state = state, onIntent = onIntent)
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
private fun AiRow(content: @Composable () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.Top,
    ) {
        TangleAvatar()
        content()
    }
}

/* --------------------------------------------------------------------------------------
 * Greeting turn — the first AI turn: greeting bubble + inline mode chips (Figma `112:759`, #100)
 * ------------------------------------------------------------------------------------ */

/**
 * The conversation's first AI turn: the greeting bubble with an avatar, then the four mode
 * chips inline underneath (§0.2 진입 시 인사 + 칩 4개). Always visible as the transcript's leading
 * item; the chip matching the active [ChatContract.State.mode] takes the Primary (violet) look so
 * the user can see and switch modes at any point without a separate header (Figma `118:1446`).
 */
@Composable
internal fun GreetingTurn(
    state: ChatContract.State,
    onIntent: (ChatContract.Intent) -> Unit,
) {
    val colors = UntangleTheme.colors
    AiRow {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(
                modifier = Modifier
                    .widthIn(max = 280.dp)
                    .clip(UntangleTheme.shapes.lg)
                    .background(colors.background.darkgray)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
            ) {
                Text(
                    text = "다시 만나서 반가워요! 오늘은 어떤 것을 도와드릴까요?",
                    style = UntangleTheme.typography.body2,
                    color = colors.label.strong,
                )
            }
            ModeChipsRow(mode = state.mode, onIntent = onIntent)
        }
    }
}

/** The four inline mode chips; the active mode's chip is Primary (violet border), the rest Neutral. */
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
 * Bubbles
 * ------------------------------------------------------------------------------------ */

/** AI co-planner bubble: avatar + left-aligned grey (`background.darkgray`) bubble (Figma `118:1446`). */
@Composable
internal fun AiMessage(text: String) {
    val colors = UntangleTheme.colors
    AiRow {
        Box(
            modifier = Modifier
                .widthIn(max = 280.dp)
                .clip(UntangleTheme.shapes.lg)
                .background(colors.background.darkgray)
                .padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
            Text(text = text, style = UntangleTheme.typography.body2, color = colors.label.strong)
        }
    }
}

/** User bubble: right-aligned lavender (`primary.lighter`) bubble with dark ink (wireframe). */
@Composable
internal fun UserMessage(text: String) {
    val colors = UntangleTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.End,
    ) {
        Box(
            modifier = Modifier
                .widthIn(max = 300.dp)
                .clip(UntangleTheme.shapes.lg)
                .background(colors.primary.lighter)
                .padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
            Text(text = text, style = UntangleTheme.typography.body2, color = colors.label.strong)
        }
    }
}

/* --------------------------------------------------------------------------------------
 * Typing indicator (design wireframe chat2) — avatar + animated loading dots bubble
 * ------------------------------------------------------------------------------------ */

@Composable
internal fun TypingIndicator() {
    val colors = UntangleTheme.colors
    AiRow {
        Box(
            modifier = Modifier
                .clip(UntangleTheme.shapes.lg)
                .background(colors.background.darkgray)
                .padding(horizontal = 16.dp, vertical = 14.dp),
        ) {
            UntangleLoadingDots()
        }
    }
}

/* --------------------------------------------------------------------------------------
 * "처리 완료" status badge (design wireframe chat3)
 * ------------------------------------------------------------------------------------ */

@Composable
internal fun ProcessingBadgeRow() {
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
            text = "처리 완료",
            style = UntangleTheme.typography.subtitle2,
            color = colors.primary.normal,
        )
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
