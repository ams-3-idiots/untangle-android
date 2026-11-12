package com.untangle.feature.plan.presentation.component

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.graphics.Shape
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
import com.untangle.core.ui.component.clockLabel
import com.untangle.feature.plan.presentation.util.hasBottomHandle
import java.time.LocalTime
import kotlin.math.roundToInt

// Figma 그림자 0 10 24 rgba(26,26,36,0.22)의 알파다. 오프셋·블러는 popElevation으로 근사한다.
private const val LIFTED_SHADOW_ALPHA = 0.22f

// Figma Shadow/Raised(y 8, blur 20, #1A1A24 18%)의 알파다.
internal const val SELECTED_SHADOW_ALPHA = 0.18f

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

private enum class DragZone { Timeline, Anytime, Outside }

@Composable
private fun DragLayer(
    drag: BlockDragState,
    lifted: BlockDragState.Lifted,
    origin: () -> Offset,
) {
    val zone by remember(drag) {
        derivedStateOf {
            when {
                drag.viewport.contains(drag.fingerRoot) -> DragZone.Timeline
                drag.anytimeArea.contains(drag.fingerRoot) -> DragZone.Anytime
                else -> DragZone.Outside
            }
        }
    }

    if ((zone == DragZone.Anytime && lifted.acceptsAnytime) || (zone == DragZone.Outside && lifted.fromAnytime)) {
        AnytimeCardLayer(drag = drag, lifted = lifted, origin = origin)
    } else {
        BlockLayer(drag = drag, lifted = lifted, origin = origin, showsTimeLabels = zone == DragZone.Timeline)
    }
}

// 가로는 줄 카드 열에 붙이고 세로만 손가락을 따른다. 잡은 높이는 카드 높이 안으로 줄여 손가락이 카드 안에 든다.
@Composable
private fun AnytimeCardLayer(
    drag: BlockDragState,
    lifted: BlockDragState.Lifted,
    origin: () -> Offset,
) {
    val density = LocalDensity.current
    val heightPx = with(density) { AnytimeCardHeight.toPx() }
    val startPx = with(density) { AnytimeCardStart.toPx() }
    val widthDp = with(density) { (drag.anytimeArea.width - startPx - AnytimeCardEnd.toPx()).toDp() }

    AnytimeCard(
        title = lifted.block.title,
        isDone = lifted.block.isDone,
        onToggleDone = {},
        onClick = {},
        modifier = Modifier
            .offset {
                val grab = (lifted.startFinger.y - lifted.blockRoot.y).coerceIn(0f, heightPx)
                IntOffset(
                    (drag.anytimeArea.left + startPx - origin().x).roundToInt(),
                    (drag.fingerRoot.y - grab - origin().y).roundToInt(),
                )
            }
            .width(widthDp)
            .liftedShadow(UntangleTheme.shapes.xxs),
    )
}

@Composable
private fun BlockLayer(
    drag: BlockDragState,
    lifted: BlockDragState.Lifted,
    origin: () -> Offset,
    showsTimeLabels: Boolean,
) {
    val startMinute by remember { derivedStateOf { drag.startMinute() } }
    val card = remember(lifted, startMinute) { lifted.block.drawnAt(startMinute) }
    val heightDp = card.heightDp
    val widthDp = with(LocalDensity.current) { lifted.blockSize.width.toDp() }

    // 오버레이 원점 기준 들린 블록의 왼쪽 위다. 레이아웃 단계에서만 읽어 손가락이 움직여도 재구성하지 않는다.
    fun blockTopLeft(): Offset = lifted.blockRoot + (drag.fingerRoot - lifted.startFinger) - origin()

    val selected = drag.selectedId == lifted.block.id

    val cardModifier = Modifier
        .offset { blockTopLeft().round() }
        .size(widthDp, heightDp.dp)
        .liftedShadow(UntangleTheme.shapes.xxs)
    when (val event = card.event) {
        null -> TimelineBlockCard(block = card, onToggleDone = {}, onClick = {}, modifier = cardModifier, isSelected = selected)
        else -> EventBlockCard(title = event.title, color = event.color, onClick = {}, modifier = cardModifier)
    }

    // 점 자리는 DayTimeline의 ResizeHandle과 같다(위는 오른쪽, 아래는 왼쪽 모서리).
    if (selected) {
        ResizeHandleDot(
            Modifier.centeredAt { blockTopLeft() + Offset(lifted.blockSize.width - ResizeHandleInset.toPx(), 0f) },
        )
        if (hasBottomHandle(card.startMinute, card.blockMinutes)) {
            ResizeHandleDot(Modifier.centeredAt { blockTopLeft() + Offset(ResizeHandleInset.toPx(), heightDp.dp.toPx()) })
        }
    }

    if (!showsTimeLabels) return
    val labelStart = UntangleTheme.dimens.space2
    val labelLeft: Density.() -> Float = { drag.viewport.left - origin().x + labelStart.toPx() }
    DragTimeLabel(
        text = clockLabel(timeOf(startMinute)),
        modifier = Modifier.centeredVerticallyAt {
            IntOffset(labelLeft().roundToInt(), blockTopLeft().y.roundToInt())
        },
    )
    DragTimeLabel(
        text = clockLabel(timeOf(startMinute + card.blockMinutes)),
        modifier = Modifier.centeredVerticallyAt {
            IntOffset(labelLeft().roundToInt(), (blockTopLeft().y + heightDp.dp.toPx()).roundToInt())
        },
    )
}

@Composable
private fun Modifier.liftedShadow(shape: Shape): Modifier =
    raisedShadow(shape, LIFTED_SHADOW_ALPHA).clearAndSetSemantics {}

@Composable
internal fun Modifier.raisedShadow(shape: Shape, alpha: Float): Modifier {
    val shadowColor = UntangleTheme.colors.label.strong.copy(alpha = alpha)
    return shadow(
        elevation = UntangleTheme.dimens.popElevation,
        shape = shape,
        ambientColor = shadowColor,
        spotColor = shadowColor,
    )
}

// Figma Label/Drag time과 달리 배경을 두지 않는다 — 뒤의 블록이 보이게 하는 사용자 결정이다.
@Composable
internal fun DragTimeLabel(
    text: String,
    modifier: Modifier = Modifier,
) {
    Text(
        text = text,
        style = UntangleTheme.typography.caption1,
        color = UntangleTheme.colors.redVivid,
        modifier = modifier,
    )
}

// 자정을 넘는 끝은 다음 날 시각으로 접힌다(24:00은 "오전 12:00"). 라벨은 자정에서 자른 카드 아래에 붙는다.
internal fun timeOf(minute: Int): LocalTime = LocalTime.MIDNIGHT.plusMinutes(minute.toLong())

internal fun Modifier.centeredVerticallyAt(position: Density.() -> IntOffset): Modifier = layout { measurable, constraints ->
    val placeable = measurable.measure(constraints)
    layout(placeable.width, placeable.height) {
        val at = position()
        placeable.place(at.x, at.y - placeable.height / 2)
    }
}

private fun Modifier.centeredAt(center: Density.() -> Offset): Modifier = layout { measurable, constraints ->
    val placeable = measurable.measure(constraints)
    layout(placeable.width, placeable.height) {
        val at = center()
        placeable.place((at.x - placeable.width / 2f).roundToInt(), (at.y - placeable.height / 2f).roundToInt())
    }
}
