package com.untangle.feature.todo.presentation.component

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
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

private const val SegmentFillDurationMillis = 320

/**
 * 할 일 1개당 칸 1개(상한 없음). 채움 방향이 파라미터인 이유: 홈([fillFromEnd] = true)은 리스트가
 * 활성 먼저·완료 뒤라 **뒤에서부터** 채워야 칸 순서 = 리스트 순서고, Revisit은 앞에서부터 채운다.
 */
@Composable
internal fun TodayProgressSegments(
    total: Int,
    completed: Int,
    modifier: Modifier = Modifier,
    fillColor: Color = UntangleTheme.colors.primary.normal,
    fillFromEnd: Boolean = true,
) {
    val colors = UntangleTheme.colors
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(SegmentGap),
    ) {
        repeat(total) { index ->
            val filled = if (fillFromEnd) index >= total - completed else index < completed
            val fill by animateColorAsState(
                targetValue = if (filled) fillColor else colors.label.disable,
                animationSpec = tween(durationMillis = SegmentFillDurationMillis),
                label = "progressSegment",
            )
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(SegmentHeight)
                    .clip(UntangleTheme.shapes.pill)
                    .background(fill),
            )
        }
    }
}
