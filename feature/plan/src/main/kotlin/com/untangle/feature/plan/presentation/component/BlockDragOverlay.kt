package com.untangle.feature.plan.presentation.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.round
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.feature.plan.presentation.util.blockHeightDp
import com.untangle.feature.plan.presentation.util.showsSubtaskMeta
import java.time.LocalTime
import kotlin.math.roundToInt

// Figma 그림자 0 10 24 rgba(26,26,36,0.22)를 고도로 근사한 색 알파다.
private const val LIFTED_SHADOW_ALPHA = 0.22f

// 화면 왼쪽에서 10dp — 타임라인 왼쪽 패딩보다 앞이라 시간 눈금 글자를 덮는다.
private val LabelStart = 10.dp
private val LabelPadding = 2.dp

@Composable
internal fun BlockDragOverlay(
    drag: BlockDragState,
    modifier: Modifier = Modifier,
) {
    var origin by remember { mutableStateOf(Offset.Zero) }

    Box(
        modifier = modifier
            .fillMaxSize()
            .onGloballyPositioned { origin = it.positionInRoot() },
    ) {
        val lifted = drag.lifted
        if (lifted != null && drag.placedStartMinute == null) {
            DragLayer(drag = drag, lifted = lifted, origin = { origin })
        }
    }
}

@Composable
private fun DragLayer(
    drag: BlockDragState,
    lifted: BlockDragState.Lifted,
    origin: () -> Offset,
) {
    val blockMinutes = lifted.block.blockMinutes
    val heightDp = blockHeightDp(blockMinutes)
    val card = remember(lifted) {
        lifted.block.copy(
            heightDp = heightDp,
            showsSubtaskMeta = lifted.block.subtaskCount > 0 && showsSubtaskMeta(heightDp),
        )
    }
    val startMinute by remember { derivedStateOf { drag.startMinute() } }
    val shadowColor = UntangleTheme.colors.label.strong.copy(alpha = LIFTED_SHADOW_ALPHA)
    val widthDp = with(LocalDensity.current) { lifted.blockSize.width.toDp() }

    // 오버레이 원점 기준 들린 블록의 왼쪽 위다. 레이아웃 단계에서만 읽어 손가락이 움직여도 재구성하지 않는다.
    fun blockTopLeft(): Offset = lifted.blockRoot + (drag.fingerRoot - lifted.startFinger) - origin()

    TimelineBlockCard(
        block = card,
        onToggleDone = {},
        onClick = {},
        modifier = Modifier
            .offset { blockTopLeft().round() }
            .size(widthDp, heightDp.dp)
            .shadow(
                elevation = UntangleTheme.dimens.popElevation,
                shape = UntangleTheme.shapes.md,
                ambientColor = shadowColor,
                spotColor = shadowColor,
            )
            .clearAndSetSemantics {},
    )

    val labelLeft: Density.() -> Float = { drag.viewport.left - origin().x + LabelStart.toPx() }
    DragTimeLabel(
        text = clockLabel(timeOf(startMinute)),
        modifier = Modifier.centeredVerticallyAt {
            IntOffset(labelLeft().roundToInt(), blockTopLeft().y.roundToInt())
        },
    )
    DragTimeLabel(
        text = clockLabel(timeOf(startMinute + blockMinutes)),
        modifier = Modifier.centeredVerticallyAt {
            IntOffset(labelLeft().roundToInt(), (blockTopLeft().y + heightDp.dp.toPx()).roundToInt())
        },
    )
}

// Figma Label/Drag time. 배경이 아래 시간 눈금 글자를 가린다.
@Composable
private fun DragTimeLabel(
    text: String,
    modifier: Modifier = Modifier,
) {
    Text(
        text = text,
        style = UntangleTheme.typography.caption1,
        color = NowLineColor,
        modifier = modifier
            .background(UntangleTheme.colors.background.basic)
            .padding(LabelPadding),
    )
}

// 1440분(24:00)은 자정으로 접혀 0시 표기가 된다.
private fun timeOf(minute: Int): LocalTime = LocalTime.MIDNIGHT.plusMinutes(minute.toLong())

private fun Modifier.centeredVerticallyAt(position: Density.() -> IntOffset): Modifier = layout { measurable, constraints ->
    val placeable = measurable.measure(constraints)
    layout(placeable.width, placeable.height) {
        val at = position()
        placeable.place(at.x, at.y - placeable.height / 2)
    }
}
