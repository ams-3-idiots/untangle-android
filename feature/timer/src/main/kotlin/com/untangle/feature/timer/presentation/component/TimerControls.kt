package com.untangle.feature.timer.presentation.component

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.untangle.core.designsystem.component.pressScaleClickable
import com.untangle.core.designsystem.theme.UntangleTheme

private val TOGGLE_SIZE = 76.dp
private val RESET_SIZE = 60.dp
private val RESET_RING_WIDTH = 1.5.dp
private val RESET_GLYPH_SIZE = 20.dp
private val RESET_GLYPH_CORNER = 4.dp

// 아래 도형 좌표·두께는 모두 이 정사각 영역 기준의 Figma 벡터 값이다.
private val GLYPH_SIZE = 28.dp

private val PAUSE_BAR_SIZE = DpSize(width = 7.dp, height = 22.dp)
private val PAUSE_BAR_CORNER = 2.5.dp
private val PAUSE_BAR_Y = 3.dp
private val PAUSE_BAR_X = listOf(5.dp, 16.dp)

private val PLAY_POINTS = listOf(7.dp to 3.5.dp, 25.dp to 14.dp, 7.dp to 24.5.dp)
private val PLAY_STROKE = 3.dp

@Composable
internal fun TimerControls(
    paused: Boolean,
    onToggle: () -> Unit,
    onReset: () -> Unit,
    toggleLabel: String,
    resetLabel: String,
    modifier: Modifier = Modifier,
) {
    val colors = UntangleTheme.colors

    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(UntangleTheme.dimens.space7),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(RESET_SIZE)
                .clip(CircleShape)
                .pressScaleClickable(onClick = onReset)
                .semantics { contentDescription = resetLabel }
                .border(RESET_RING_WIDTH, colors.label.assistive, CircleShape),
        ) {
            Box(
                modifier = Modifier
                    .size(RESET_GLYPH_SIZE)
                    .background(colors.label.neutral, RoundedCornerShape(RESET_GLYPH_CORNER)),
            )
        }

        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(TOGGLE_SIZE)
                .clip(CircleShape)
                .pressScaleClickable(onClick = onToggle)
                .semantics { contentDescription = toggleLabel }
                .background(colors.primary.strong, CircleShape),
        ) {
            Canvas(modifier = Modifier.size(GLYPH_SIZE)) {
                if (paused) drawPlay(colors.staticWhite) else drawPause(colors.staticWhite)
            }
        }
    }
}

private fun DrawScope.drawPause(color: Color) {
    val barSize = Size(PAUSE_BAR_SIZE.width.toPx(), PAUSE_BAR_SIZE.height.toPx())
    val corner = CornerRadius(PAUSE_BAR_CORNER.toPx())
    PAUSE_BAR_X.forEach { x ->
        drawRoundRect(
            color = color,
            topLeft = Offset(x.toPx(), PAUSE_BAR_Y.toPx()),
            size = barSize,
            cornerRadius = corner,
        )
    }
}

private fun DrawScope.drawPlay(color: Color) {
    val path = Path().apply {
        PLAY_POINTS.forEachIndexed { index, (x, y) ->
            if (index == 0) moveTo(x.toPx(), y.toPx()) else lineTo(x.toPx(), y.toPx())
        }
        close()
    }
    drawPath(path = path, color = color)
    // 채움만으로는 꼭짓점이 뾰족하다 — 같은 경로를 둥근 join으로 덧그려 모서리를 깎는다.
    drawPath(
        path = path,
        color = color,
        style = Stroke(width = PLAY_STROKE.toPx(), join = StrokeJoin.Round, cap = StrokeCap.Round),
    )
}

@Preview(showBackground = true)
@Composable
private fun TimerControlsPreview() {
    UntangleTheme {
        Column(
            verticalArrangement = Arrangement.spacedBy(UntangleTheme.dimens.space4),
            modifier = Modifier
                .background(UntangleTheme.colors.background.gray)
                .padding(UntangleTheme.dimens.space4),
        ) {
            TimerControls(
                paused = false,
                onToggle = {},
                onReset = {},
                toggleLabel = "중지",
                resetLabel = "초기화",
            )
            TimerControls(
                paused = true,
                onToggle = {},
                onReset = {},
                toggleLabel = "재개",
                resetLabel = "초기화",
            )
        }
    }
}
