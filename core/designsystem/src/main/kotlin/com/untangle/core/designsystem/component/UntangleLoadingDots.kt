package com.untangle.core.designsystem.component

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.untangle.core.designsystem.theme.UntangleTheme

/** One full wave (4 design frames × 300ms): rest → dot1 hop → dot2 hop → dot3 hop. */
private const val CYCLE_MILLIS = 1200
private const val FRAME_MILLIS = CYCLE_MILLIS / 4
private const val DOT_COUNT = 3

/** Gap between dot edges (design: 8dp centre spacing − 5dp dot). */
private val DotGap = 3.dp

/** How far a dot hops upward at its peak (from the design frames). */
private val DotRise = 3.dp

/**
 * Three-dot loading indicator (Figma [Component] Etc — Etc/Loading `112:963`, #97):
 * 5dp `label.assistive` dots on an 8dp centre rhythm, hopping 3dp upward one after
 * another (the design's four frames = rest, dot1 up, dot2 up, dot3 up), looping forever.
 * The generic form of feature:chat's private `TypingIndicator` — swapping that consumer
 * is out of #97's scope (atom only).
 *
 * Stateless and box-sized to `dotSize + 3dp` tall so the hop stays inside the layout.
 *
 * @param color dot fill; defaults to the design's `label.assistive`.
 * @param dotSize diameter of one dot (design: 5dp).
 */
@Composable
fun UntangleLoadingDots(
    modifier: Modifier = Modifier,
    color: Color = UntangleTheme.colors.label.assistive,
    dotSize: Dp = 5.dp,
) {
    val transition = rememberInfiniteTransition(label = "loadingDots")
    val risePx = with(LocalDensity.current) { DotRise.toPx() }
    Row(
        horizontalArrangement = Arrangement.spacedBy(DotGap),
        verticalAlignment = Alignment.Bottom,
        modifier = modifier.height(dotSize + DotRise),
    ) {
        repeat(DOT_COUNT) { index ->
            // Dot N hops during its own frame window and rests otherwise.
            val hopStart = (index + 1) * FRAME_MILLIS
            val rise by transition.animateFloat(
                initialValue = 0f,
                targetValue = 0f,
                animationSpec = infiniteRepeatable(
                    animation = keyframes {
                        durationMillis = CYCLE_MILLIS
                        0f at hopStart using FastOutSlowInEasing
                        1f at hopStart + FRAME_MILLIS / 2 using FastOutSlowInEasing
                        0f at hopStart + FRAME_MILLIS
                    },
                ),
                label = "dotRise$index",
            )
            Box(
                modifier = Modifier
                    .graphicsLayer { translationY = -risePx * rise }
                    .size(dotSize)
                    .clip(UntangleTheme.shapes.pill)
                    .background(color),
            )
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun UntangleLoadingDotsPreview() {
    UntangleTheme {
        UntangleLoadingDots(modifier = Modifier.padding(8.dp))
    }
}
