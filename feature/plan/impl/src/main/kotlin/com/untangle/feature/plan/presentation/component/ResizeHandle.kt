package com.untangle.feature.plan.presentation.component

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitVerticalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.verticalDrag
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.feature.plan.presentation.contract.PlanContract.TimelineBlock
import com.untangle.feature.plan.presentation.util.ResizeEdge
import kotlin.coroutines.cancellation.CancellationException

private val HandleSize = 12.dp
private val HandleBorderWidth = 1.5.dp
internal val ResizeHandleTouchSize = 48.dp
internal val ResizeHandleInset = 22.dp

// 터치 상자는 블록 안쪽으로 이만큼(짧은 블록은 높이의 절반)만 들어오고 나머지는 바깥으로 뻗는다.
// 대칭으로 두면 짧은 블록에서 체크박스와 반대쪽 점의 터치를 가로챈다.
internal val ResizeHandleMaxInward = 12.dp

// 눌림을 소비해 빈 곳 탭(선택 해제)과 부모 스크롤이 받지 않게 한다.
// block은 끌기를 시작할 때만 읽는다 — 끄는 중에는 새 길이로 다시 그려진 블록이 들어오므로 pointerInput 키로 쓰지 않는다.
@Composable
internal fun ResizeHandle(
    block: TimelineBlock,
    edge: ResizeEdge,
    inward: Dp,
    drag: BlockDragState,
    onResize: (startMinute: Int, minutes: Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val currentBlock by rememberUpdatedState(block)
    val currentOnResize by rememberUpdatedState(onResize)
    val handle = remember { CardCoordinates() }

    Box(
        modifier = modifier
            .size(ResizeHandleTouchSize)
            .onPlaced { handle.value = it }
            .pointerInput(block.id, edge, density) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    down.consume()
                    val first = awaitVerticalTouchSlopOrCancellation(down.id) { change, _ -> change.consume() }
                        ?: return@awaitEachGesture
                    val coordinates = handle.value ?: return@awaitEachGesture
                    // 누른 자리에서 재야 slop만큼 점이 손가락보다 뒤처지지 않는다.
                    if (!drag.startResize(currentBlock, edge, coordinates.localToRoot(down.position), density)) {
                        return@awaitEachGesture
                    }
                    drag.moveTo(coordinates.localToRoot(first.position))
                    try {
                        val completed = verticalDrag(first.id) { change ->
                            change.consume()
                            drag.moveTo(coordinates.localToRoot(change.position))
                        }
                        if (completed) finishResize(drag, currentOnResize) else drag.clearResize()
                    } catch (e: CancellationException) {
                        drag.clearResize()
                        throw e
                    }
                }
            },
        contentAlignment = Alignment.TopCenter,
    ) {
        val dotCenter = if (edge == ResizeEdge.Top) ResizeHandleTouchSize - inward else inward
        ResizeHandleDot(Modifier.offset(y = dotCenter - HandleSize / 2))
    }
}

@Composable
internal fun ResizeHandleDot(modifier: Modifier = Modifier) {
    val colors = UntangleTheme.colors
    Box(
        modifier = modifier
            .size(HandleSize)
            .background(colors.staticWhite, CircleShape)
            .border(HandleBorderWidth, colors.label.strong, CircleShape),
    )
}

private fun finishResize(drag: BlockDragState, onResize: (startMinute: Int, minutes: Int) -> Unit) {
    val base = drag.resizing?.block
    val resized = drag.resized()
    if (base == null || resized == null || (resized.startMinute == base.startMinute && resized.minutes == base.blockMinutes)) {
        drag.clearResize()
        return
    }
    if (base.event == null) drag.placeResize(resized) else drag.clearResize()
    onResize(resized.startMinute, resized.minutes)
}
