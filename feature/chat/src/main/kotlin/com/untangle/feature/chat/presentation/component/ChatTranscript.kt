package com.untangle.feature.chat.presentation.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.untangle.core.designsystem.component.UntangleLoadingDots
import com.untangle.core.designsystem.icon.UntangleIcons
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.feature.chat.presentation.ChatContract
import com.untangle.feature.chat.presentation.ChatMessage

/* --------------------------------------------------------------------------------------
 * Transcript dispatch — routes each derived [ChatMessage] to its matching composable
 * (presentation/component, TEA-296 · #75). The rich result markers ([ChatMessage.Confirmation]/
 * [ChatMessage.WhatNowPick]) render the confirmation UI in ChatConfirmation.kt.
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
    }
}

/* --------------------------------------------------------------------------------------
 * Bubbles
 * ------------------------------------------------------------------------------------ */

/** AI co-planner bubble: left-aligned grey (`background.darkgray`) bubble (design wireframe chat1/2). */
@Composable
internal fun AiMessage(text: String) {
    val colors = UntangleTheme.colors
    Row(modifier = Modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .widthIn(max = 300.dp)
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
 * Typing indicator (design wireframe chat2)
 * ------------------------------------------------------------------------------------ */

@Composable
internal fun TypingIndicator() {
    val colors = UntangleTheme.colors
    Row(modifier = Modifier.fillMaxWidth()) {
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
