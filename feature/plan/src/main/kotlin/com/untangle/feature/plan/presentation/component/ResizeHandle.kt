package com.untangle.feature.plan.presentation.component

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitVerticalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.verticalDrag
import androidx.compose.foundation.layout.Box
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
import androidx.compose.ui.unit.dp
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.feature.plan.presentation.contract.PlanContract.TimelineBlock
import com.untangle.feature.plan.presentation.util.ResizeEdge
import kotlin.coroutines.cancellation.CancellationException

private val HandleSize = 12.dp
private val HandleBorderWidth = 1.5.dp
internal val ResizeHandleTouchSize = 48.dp

// 위쪽 점은 블록 오른쪽 끝에서, 아래쪽 점은 왼쪽 끝에서 이만큼 안쪽에 중심이 놓인다.
internal val ResizeHandleInset = 22.dp

// 점은 블록 밖으로 튀어나오므로 카드의 clip 밖에서 블록 영역의 자식으로 그린다.
// 눌림을 소비해 빈 곳 탭(선택 해제)과 부모 스크롤이 받지 않게 한다.
// block은 끌기를 시작할 때만 읽는다 — 끄는 중에는 새 길이로 다시 그려진 블록이 들어오므로 pointerInput 키로 쓰지 않는다.
@Composable
internal fun ResizeHandle(
    block: TimelineBlock,
    edge: ResizeEdge,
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
            .pointerInput(block.taskId, edge, density) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    down.consume()
                    val first = awaitVerticalTouchSlopOrCancellation(down.id) { change, _ -> change.consume() }
                        ?: return@awaitEachGesture
                    val coordinates = handle.value ?: return@awaitEachGesture
                    if (!drag.startResize(currentBlock, edge, coordinates.localToRoot(first.position), density)) {
                        return@awaitEachGesture
                    }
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
        contentAlignment = Alignment.Center,
    ) {
        val colors = UntangleTheme.colors
        Box(
            modifier = Modifier
                .size(HandleSize)
                .background(colors.staticWhite, CircleShape)
                .border(HandleBorderWidth, colors.label.strong, CircleShape),
        )
    }
}

// 기준과 같으면 쓰지 않고, 다르면 State가 따라올 때까지 놓은 값으로 그리게 두고 쓴다.
private fun finishResize(drag: BlockDragState, onResize: (startMinute: Int, minutes: Int) -> Unit) {
    val base = drag.resizing?.block
    val resized = drag.resized()
    if (base == null || resized == null || (resized.startMinute == base.startMinute && resized.minutes == base.blockMinutes)) {
        drag.clearResize()
        return
    }
    drag.placeResize(resized)
    onResize(resized.startMinute, resized.minutes)
}
