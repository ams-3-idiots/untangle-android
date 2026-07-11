package com.untangle.feature.chat.presentation.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.untangle.core.designsystem.component.pressScaleClickable
import com.untangle.core.designsystem.icon.UntangleIcons
import com.untangle.core.designsystem.theme.UntangleTheme

/* --------------------------------------------------------------------------------------
 * Reset control — screen-only composable for the Chat overlay (presentation/component, TEA-296 · #75).
 * ------------------------------------------------------------------------------------ */

/**
 * The 처음으로 reset control — a **fixed floating** button, overlaid at the top-left of the chat area
 * by [com.untangle.feature.chat.presentation.ChatScreen] rather than laid out as a header row (#117
 * 후속). It therefore reserves no header space and never covers the transcript as a sticky bar; it
 * simply stays pinned in the corner while the conversation scrolls beneath it. There is no title, no
 * close (X) (the app-owned sheet is dismissed by swipe/scrim), and no "쪼갤 항목" context card — the
 * Split target is conveyed by the AI's schedule question, not a pinned header (#117 후속).
 *
 * A local button (not the shared `UntangleIconButton` atom) because the Box atom renders its glyph at
 * 22dp (44×0.5) and can't be overridden — this design wants the Btn/Icon Box look (44dp white rounded
 * square) with a **24dp** Refresh glyph (#117).
 */
@Composable
internal fun ChatResetButton(onReset: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .size(44.dp)
            .clip(UntangleTheme.shapes.sm)
            .background(UntangleTheme.colors.background.basic)
            .pressScaleClickable(onClick = onReset),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = UntangleIcons.Refresh,
            contentDescription = "처음으로",
            tint = UntangleTheme.colors.label.strong,
            modifier = Modifier.size(24.dp),
        )
    }
}
