package com.untangle.feature.chat.presentation.component

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material.icons.outlined.ThumbDown
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.untangle.core.designsystem.component.UntangleIconButton
import com.untangle.core.designsystem.component.UntangleIconButtonStyle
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
        is ChatMessage.Ai -> AiMessage(
            text = message.text,
            thumbedUp = message.id in state.thumbsUpIds,
            onThumbsUp = { onIntent(ChatContract.Intent.ThumbsUp(message.id)) },
            onReport = { onIntent(ChatContract.Intent.ReportMessage(message.id)) },
        )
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

/**
 * AI co-planner bubble: left-aligned grey (`background.darkgray`) bubble (design wireframe chat1/2)
 * with a 👍/👎 feedback action row underneath [#91]. 👍 toggles a thumbs-up visual ([thumbedUp] →
 * filled glyph) and 👎 opens the report modal. Both are small `Plain` [UntangleIconButton]s (neutral
 * tint, no raw colors); [onThumbsUp]/[onReport] carry the message id from the caller.
 */
@Composable
internal fun AiMessage(
    text: String,
    thumbedUp: Boolean,
    onThumbsUp: () -> Unit,
    onReport: () -> Unit,
) {
    val colors = UntangleTheme.colors
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(UntangleTheme.dimens.space1),
    ) {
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
        Row(
            horizontalArrangement = Arrangement.spacedBy(UntangleTheme.dimens.space1),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .clip(UntangleTheme.shapes.lg)
                .background(colors.background.darkgray)
                .padding(horizontal = 16.dp, vertical = 14.dp),
        ) {
            repeat(3) { index -> TypingDot(delayMillis = index * 160) }
        }
    }
}

/** One pulsing dot of the typing indicator (staggered by [delayMillis]). */
@Composable
internal fun TypingDot(delayMillis: Int) {
    val transition = rememberInfiniteTransition(label = "typing-dot")
    val dotAlpha by transition.animateFloat(
        initialValue = 0.3f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 500, delayMillis = delayMillis, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "dot-alpha",
    )
    Box(
        modifier = Modifier
            .size(UntangleTheme.dimens.space2)
            .clip(UntangleTheme.shapes.pill)
            .background(UntangleTheme.colors.label.neutral)
            .alpha(dotAlpha),
    )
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
            imageVector = Icons.Filled.AutoAwesome,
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
