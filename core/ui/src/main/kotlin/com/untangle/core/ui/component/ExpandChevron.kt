package com.untangle.core.ui.component

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import com.untangle.core.designsystem.component.pressScaleClickable
import com.untangle.core.designsystem.icon.UntangleIcons

/** 펼친 상태는 Arrow_d를 180° 돌려 Arrow_u로 그린다. 크기와 두 색은 쓰는 탭의 디자인이 정한다. */
@Composable
fun ExpandChevron(
    expanded: Boolean,
    onToggle: () -> Unit,
    contentDescription: String,
    size: Dp,
    collapsedTint: Color,
    expandedTint: Color,
    modifier: Modifier = Modifier,
) {
    val rotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        label = "cardChevron",
    )
    val tint by animateColorAsState(
        targetValue = if (expanded) expandedTint else collapsedTint,
        label = "cardChevronTint",
    )
    Icon(
        imageVector = UntangleIcons.ArrowDown,
        contentDescription = contentDescription,
        tint = tint,
        modifier = modifier
            .pressScaleClickable(onClick = onToggle)
            .size(size)
            .rotate(rotation),
    )
}
