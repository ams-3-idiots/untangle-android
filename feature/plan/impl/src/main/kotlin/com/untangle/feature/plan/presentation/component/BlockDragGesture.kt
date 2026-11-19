package com.untangle.feature.plan.presentation.component

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.foundation.gestures.awaitTouchSlopOrCancellation
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.feature.plan.presentation.contract.PlanContract.TimelineBlock
import com.untangle.feature.plan.presentation.util.DropTarget
import com.untangle.feature.plan.presentation.util.startMinuteAt
import java.time.LocalTime
import kotlin.coroutines.cancellation.CancellationException

// 좌표를 State에 담으면 스크롤 프레임마다 재구성되므로 살아 있는 LayoutCoordinates만 쥔다.
internal class CardCoordinates {
    var value: LayoutCoordinates? = null
}

// detectDragGesturesAfterLongPress는 Main pass에서 소비해, 자식인 체크박스가 길게 누른 뒤 뗀 up을 탭으로 받아 완료가 토글된다.
// 인정 뒤에는 Initial pass에서 소비해 체크박스·clickable·부모 스크롤이 모두 소비된 이벤트를 보게 한다.
@Composable
internal fun Modifier.blockDragGesture(
    block: TimelineBlock,
    drag: BlockDragState,
    onDrop: (LocalTime?) -> Unit,
    fromAnytime: Boolean = false,
    onSelect: (() -> Unit)? = null,
): Modifier {
    val density = LocalDensity.current
    val timelineVerticalPadding = UntangleTheme.dimens.space4
    val currentBlock by rememberUpdatedState(block)
    val currentOnDrop by rememberUpdatedState(onDrop)
    val currentOnSelect by rememberUpdatedState(onSelect)
    val card = remember { CardCoordinates() }

    return this
        .onPlaced { card.value = it }
        .pointerInput(block.id, density, timelineVerticalPadding) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                val selected = currentOnSelect != null && drag.selectedId == currentBlock.id
                val press = (if (selected) awaitDragOrLongPress(down) else awaitLongPressOrCancellation(down.id))
                    ?: return@awaitEachGesture
                val coordinates = card.value ?: return@awaitEachGesture
                val scroll = drag.timelineScroll ?: return@awaitEachGesture
                // 다른 손가락이 끄는 중이면 그 상태를 덮지 않는다.
                if (drag.isGesturing) return@awaitEachGesture
                currentOnSelect?.invoke()
                val blockRoot = coordinates.positionInRoot()
                // 줄 카드의 블록은 시작 분이 0이라, 들 때 한 번 같은 화면 높이의 타임라인 시작 분으로 바꾼다. 그 뒤로는 타임라인 블록과 같은 상대 공식을 쓴다.
                val lifted = if (fromAnytime) {
                    val topInContentDp = (blockRoot.y - drag.viewport.top + scroll.value) / density.density - timelineVerticalPadding.value
                    currentBlock.copy(startMinute = startMinuteAt(topInContentDp))
                } else {
                    currentBlock
                }
                drag.start(
                    block = lifted,
                    blockRoot = blockRoot,
                    blockSize = coordinates.size,
                    // 누른 자리에서 재야 slop만큼 블록이 손가락보다 뒤처지지 않는다.
                    fingerRoot = coordinates.localToRoot(down.position),
                    scroll = scroll,
                    density = density,
                    fromAnytime = fromAnytime,
                )
                drag.moveTo(coordinates.localToRoot(press.position))
                try {
                    while (true) {
                        val change = awaitPointerEvent(PointerEventPass.Initial)
                            .changes
                            .firstOrNull { it.id == press.id }
                        if (change == null) {
                            drag.clear()
                            break
                        }
                        // OS가 취소한 터치는 이미 소비된 up으로 와서, 놓기가 아니라 원래 자리로 돌린다.
                        val cancelled = change.isConsumed
                        change.consume()
                        if (!change.pressed) {
                            when (val target = if (cancelled) null else drag.drop(viewConfiguration.touchSlop)) {
                                is DropTarget.Timeline -> {
                                    val minute = target.startMinute
                                    if (currentBlock.event == null) {
                                        drag.place(minute)
                                        drag.dropResizePending = drag.lifted?.fromAnytime == true
                                    } else {
                                        drag.clear()
                                    }
                                    currentOnDrop(LocalTime.of(minute / 60, minute % 60))
                                }
                                DropTarget.Anytime -> {
                                    drag.clear()
                                    drag.dropResizePending = true
                                    currentOnDrop(null)
                                }
                                null -> drag.clear()
                            }
                            break
                        }
                        drag.moveTo(coordinates.localToRoot(change.position))
                    }
                } catch (e: CancellationException) {
                    drag.clear()
                    throw e
                }
            }
        }
}

// 인정 뒤에는 blockDragGesture처럼 Initial pass에서 소비해 체크박스·clickable이 그 손뗌을 받지 않게 한다.
@Composable
internal fun Modifier.blockSelectGesture(onSelect: () -> Unit): Modifier {
    val currentOnSelect by rememberUpdatedState(onSelect)

    return pointerInput(Unit) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            val press = awaitLongPressOrCancellation(down.id) ?: return@awaitEachGesture
            currentOnSelect()
            while (true) {
                val change = awaitPointerEvent(PointerEventPass.Initial)
                    .changes
                    .firstOrNull { it.id == press.id } ?: break
                change.consume()
                if (!change.pressed) break
            }
        }
    }
}

// 선택된 블록은 slop을 넘으면 바로 든다. 넘기 전에 길게 누름 시간이 지나면 길게 누른 것처럼 누른 자리에서 든다.
private suspend fun AwaitPointerEventScope.awaitDragOrLongPress(down: PointerInputChange): PointerInputChange? {
    var dragged: PointerInputChange? = null
    val timedOut = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
        dragged = awaitTouchSlopOrCancellation(down.id) { change, _ -> change.consume() }
    } == null
    return if (timedOut) down else dragged
}
