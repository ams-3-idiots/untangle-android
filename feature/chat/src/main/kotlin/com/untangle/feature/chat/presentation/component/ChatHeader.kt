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
 * Header — screen-only composables for the Chat overlay (presentation/component, TEA-296 · #75).
 * ------------------------------------------------------------------------------------ */

/**
 * Compact top bar for an active conversation (Figma `118:1446`, #100). The design has no big
 * "AI Co-Planner" title — the greeting is the transcript's first AI turn (`GreetingTurn`); this
 * header just keeps the 처음으로 reset accessible (top-right) and mounts the Split context card.
 * Renders nothing in the idle ([ChatMode.None]) state so the empty screen is just the greeting.
 */
@Composable
internal fun ChatHeader(
    state: ChatContract.State,
    onReset: () -> Unit,
) {
    if (state.mode == ChatMode.None) return
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = UntangleTheme.dimens.gutter)
            .padding(top = 8.dp, bottom = 4.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.End,
        ) {
            // 처음으로 reset — a quiet utility control (compact top bar) → Btn/Icon square (44×44 white r10).
            UntangleIconButton(
                icon = UntangleIcons.Refresh,
                onClick = onReset,
                contentDescription = "처음으로",
                style = UntangleIconButtonStyle.Neutral,
                shape = UntangleIconButtonShape.Box,
            )
        }

        if (state.mode == ChatMode.Split && state.splitTarget != null) {
            Spacer(Modifier.height(12.dp))
            ContextCard(title = state.splitTarget)
        }
    }
}

/** "대화 중인 항목" context card mounted for a context-entered Split (§5 (b)). */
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
