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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.TrackChanges
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.untangle.core.designsystem.component.UntangleCard
import com.untangle.core.designsystem.component.pressScaleClickable
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.feature.chat.presentation.ChatContract
import com.untangle.feature.chat.presentation.ChatMode

/* --------------------------------------------------------------------------------------
 * Header — screen-only composables for the Chat overlay (presentation/component, TEA-296 · #75).
 * ------------------------------------------------------------------------------------ */

/** "AI Co-Planner" title + reset control (when a mode is active) + Split context card. */
@Composable
internal fun ChatHeader(
    state: ChatContract.State,
    onReset: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = UntangleTheme.dimens.gutter)
            .padding(top = 16.dp, bottom = 8.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "AI Co-Planner",
                style = UntangleTheme.typography.title1,
                color = UntangleTheme.colors.label.strong,
                modifier = Modifier.weight(1f),
            )
            if (state.mode != ChatMode.None) {
                IconPill(
                    icon = Icons.Filled.Refresh,
                    contentDescription = "처음으로",
                    onClick = onReset,
                )
            }
        }

        if (state.mode == ChatMode.Split && state.splitTarget != null) {
            Spacer(Modifier.height(12.dp))
            ContextCard(title = state.splitTarget)
        }
    }
}

/** 38dp round paper-sunk pill holding a single icon (header control). */
@Composable
internal fun IconPill(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .pressScaleClickable(onClick = onClick)
            .size(38.dp)
            .clip(UntangleTheme.shapes.pill)
            .background(UntangleTheme.colors.background.darkgray),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = UntangleTheme.colors.label.strong,
            modifier = Modifier.size(20.dp),
        )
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
                    imageVector = Icons.Filled.TrackChanges,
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
