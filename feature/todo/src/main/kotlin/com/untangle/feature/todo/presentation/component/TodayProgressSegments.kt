package com.untangle.feature.todo.presentation.component

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.untangle.core.designsystem.theme.UntangleTheme

private val SegmentHeight = 6.dp

private val SegmentGap = 5.dp

/**
 * 할 일 1개당 칸 1개(상한 없음). 완료 개수를 진행률 하나로 환산해 **첫 칸부터 순서대로** 차오르므로,
 * 몇 번째 할 일을 완료했는지는 채움 위치에 영향을 주지 않는다.
 */
@Composable
internal fun TodayProgressSegments(
    total: Int,
    completed: Int,
    modifier: Modifier = Modifier,
    fillColor: Color = UntangleTheme.colors.primary.normal,
) {
    val colors = UntangleTheme.colors
    val motion = UntangleTheme.motion
    val progress by animateFloatAsState(
        targetValue = if (total > 0) completed.toFloat() / total else 0f,
        animationSpec = motion.spec(motion.durationSlow),
        label = "todayProgress",
    )
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(SegmentGap),
    ) {
        repeat(total) { index ->
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(SegmentHeight)
                    .clip(UntangleTheme.shapes.pill)
                    .background(colors.label.disable),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(segmentFill(progress, total, index))
                        .fillMaxHeight()
                        .background(fillColor),
                )
            }
        }
    }
}

/** 전체 진행률 [progress] 가운데 [index]번 칸이 받는 몫(0~1). */
internal fun segmentFill(progress: Float, total: Int, index: Int): Float =
    (progress * total - index).coerceIn(0f, 1f)
