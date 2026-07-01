package com.untangle.feature.chat.presentation

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.untangle.core.designsystem.theme.UntangleTheme

/**
 * AI co-planner message: a small avatar row ("AI 코플래너") above a white bubble with a
 * hairline, soft card shadow and a radius-16 shape whose top-left corner is tightened
 * to 6dp (DESIGN-SPEC §3). Feature-local — chat bubbles are chat-specific, so they
 * live here rather than in core:designsystem.
 */
@Composable
internal fun AiMessage(
    text: String,
    modifier: Modifier = Modifier,
) {
    val colors = UntangleTheme.colors
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(UntangleTheme.dimens.avatar)
                    .clip(UntangleTheme.shapes.pill)
                    .background(colors.sageTint),
            ) {
                Icon(
                    imageVector = Icons.Filled.AutoAwesome,
                    contentDescription = null,
                    tint = colors.sageDeep,
                    modifier = Modifier.size(14.dp),
                )
            }
            Text(
                text = "AI 코플래너",
                style = UntangleTheme.typography.labelMedium,
                color = colors.inkSoft,
                fontWeight = FontWeight.Bold,
            )
        }

        val bubbleShape = RoundedCornerShape(topStart = 6.dp, topEnd = 16.dp, bottomEnd = 16.dp, bottomStart = 16.dp)
        Box(
            modifier = Modifier
                .widthIn(max = 300.dp)
                .shadow(UntangleTheme.dimens.cardElevation, bubbleShape, clip = false)
                .clip(bubbleShape)
                .background(colors.white)
                .border(UntangleTheme.dimens.hairline, colors.border, bubbleShape)
                .padding(horizontal = 16.dp, vertical = 13.dp),
        ) {
            Text(
                text = text,
                style = UntangleTheme.typography.bodyMedium,
                color = colors.ink,
            )
        }
    }
}

/**
 * User message: right-aligned sage bubble with white text and a radius-16 shape whose
 * bottom-right corner is tightened to 6dp (DESIGN-SPEC §3). Feature-local.
 */
@Composable
internal fun UserMessage(
    text: String,
    modifier: Modifier = Modifier,
) {
    val colors = UntangleTheme.colors
    val bubbleShape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp, bottomEnd = 6.dp, bottomStart = 16.dp)
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.End,
    ) {
        Box(
            modifier = Modifier
                .widthIn(max = 300.dp)
                .clip(bubbleShape)
                .background(colors.sage)
                .padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
            Text(
                text = text,
                style = UntangleTheme.typography.bodyMedium,
                color = colors.white,
            )
        }
    }
}
