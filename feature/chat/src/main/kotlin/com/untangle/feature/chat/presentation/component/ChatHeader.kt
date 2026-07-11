package com.untangle.feature.chat.presentation.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.untangle.core.designsystem.component.UntangleCard
import com.untangle.core.designsystem.component.UntangleIconButton
import com.untangle.core.designsystem.component.UntangleIconButtonShape
import com.untangle.core.designsystem.component.UntangleIconButtonStyle
import com.untangle.core.designsystem.icon.UntangleIcons
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.feature.chat.presentation.ChatContract
import com.untangle.feature.chat.presentation.ChatMode

/* --------------------------------------------------------------------------------------
 * Header — screen-only composable for the Chat overlay (presentation/component, TEA-296 · #75).
 * ------------------------------------------------------------------------------------ */

/**
 * Compact top bar (Figma [Chat] frames). The design has no big "AI Co-Planner" title — the greeting
 * is the transcript's first AI turn — and no close (X): the app-owned sheet is dismissed by
 * swipe/scrim, and 저장 continues in-conversation (#117 §2). So the header holds only the 처음으로 reset
 * (when a mode is active) and the Split context card (context-entered Split). When neither applies
 * (idle greeting), the header renders nothing.
 */
@Composable
internal fun ChatHeader(
    state: ChatContract.State,
    onReset: () -> Unit,
) {
    val showReset = state.mode != ChatMode.None
    val showContext = state.mode == ChatMode.Split && state.splitTarget != null
    if (!showReset && !showContext) return // Idle: no header chrome above the greeting.

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = UntangleTheme.dimens.gutter)
            .padding(top = 8.dp, bottom = 4.dp),
    ) {
        if (showReset) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
            ) {
                // 처음으로 reset — a quiet utility control (Btn/Icon square).
                UntangleIconButton(
                    icon = UntangleIcons.Refresh,
                    onClick = onReset,
                    contentDescription = "처음으로",
                    style = UntangleIconButtonStyle.Neutral,
                    shape = UntangleIconButtonShape.Box,
                )
            }
        }

        if (showContext) {
            if (showReset) Spacer(Modifier.height(12.dp))
            ContextCard(title = state.splitTarget!!)
        }
    }
}

/** "쪼갤 항목" context card mounted for a context-entered Split (§5 (b)). */
@Composable
internal fun ContextCard(title: String) {
    val colors = UntangleTheme.colors
    UntangleCard(
        modifier = Modifier.fillMaxWidth(),
        shape = UntangleTheme.shapes.lg,
        contentPadding = PaddingValues(horizontal = 13.dp, vertical = 11.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(UntangleTheme.dimens.iconTile)
                    .clip(UntangleTheme.shapes.sm)
                    .background(colors.primary.lighter),
            ) {
                Icon(
                    imageVector = UntangleIcons.Target,
                    contentDescription = null,
                    tint = colors.primary.dark,
                    modifier = Modifier.size(16.dp),
                )
            }
            Column {
                Text(
                    text = "쪼갤 항목",
                    style = UntangleTheme.typography.caption2,
                    color = colors.label.neutral,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = title,
                    style = UntangleTheme.typography.body3,
                    color = colors.label.strong,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
