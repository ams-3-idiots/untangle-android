package com.untangle.feature.timer.presentation.component

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.untangle.core.designsystem.theme.UntangleTheme

private val RING_DIAMETER = 290.dp
private val RING_STROKE = 14.dp
private const val TWELVE_O_CLOCK = -90f
private const val FULL_TURN = 360f

@Composable
internal fun TimerRing(
    progress: Float,
    color: Color,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val trackColor = UntangleTheme.colors.label.disable
    val sweep = FULL_TURN * progress

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier.size(RING_DIAMETER),
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val stroke = Stroke(width = RING_STROKE.toPx(), cap = StrokeCap.Butt)
            // 호는 경로 중심을 따라 그려지므로 선 두께의 절반을 물려 넣어야 안팎이 잘리지 않는다.
            val inset = stroke.width / 2
            val arcSize = Size(size.width - stroke.width, size.height - stroke.width)

            drawArc(
                color = trackColor,
                startAngle = TWELVE_O_CLOCK,
                sweepAngle = FULL_TURN,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = arcSize,
                style = stroke,
            )
            drawArc(
                color = color,
                startAngle = TWELVE_O_CLOCK,
                sweepAngle = sweep,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = arcSize,
                style = stroke,
            )
        }
        content()
    }
}

@Preview(showBackground = true)
@Composable
private fun TimerRingPreview() {
    UntangleTheme {
        Box(
            modifier = Modifier
                .background(UntangleTheme.colors.background.gray)
                .padding(UntangleTheme.dimens.space4),
        ) {
            TimerRing(progress = 0.35f, color = UntangleTheme.colors.primary.strong) {
                Text(
                    text = "18:42",
                    style = UntangleTheme.typography.display1,
                    color = UntangleTheme.colors.label.strong,
                    modifier = Modifier.align(Alignment.Center),
                )
            }
        }
    }
}
