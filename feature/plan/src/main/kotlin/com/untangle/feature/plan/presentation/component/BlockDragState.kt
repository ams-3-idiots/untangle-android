package com.untangle.feature.plan.presentation.component

import androidx.compose.foundation.ScrollState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import com.untangle.feature.plan.presentation.contract.PlanContract.TimelineBlock
import com.untangle.feature.plan.presentation.util.DropTarget
import com.untangle.feature.plan.presentation.util.dropStartMinute
import com.untangle.feature.plan.presentation.util.dropTarget
import kotlin.math.abs

@Stable
internal class BlockDragState {
    class Lifted(
        val block: TimelineBlock,
        val blockRoot: Offset,
        val blockSize: IntSize,
        val startFinger: Offset,
        val scroll: ScrollState,
        val startScroll: Int,
        val density: Density,
        val fromAnytime: Boolean = false,
    )

    // 끄는 중과 놓은 뒤(placedStartMinute != null) 모두 값이 있다.
    var lifted: Lifted? by mutableStateOf(null)
        private set

    var placedStartMinute: Int? by mutableStateOf(null)
        private set

    var fingerRoot: Offset by mutableStateOf(Offset.Zero)
        private set

    var viewport: Rect by mutableStateOf(Rect.Zero)

    var timelineScroll: ScrollState? = null

    // 놓은 뒤 처음 바뀐 언제든지 줄 높이만 타임라인 스크롤로 갚는다. 쓰기가 같은 프레임에 방출까지 마칠 수 있어 대기 값으로는 놓기를 가리지 못한다.
    // 높이가 안 바뀐 놓기(타임라인 안 옮기기·접힌 줄) 뒤에는 다음 높이 변화나 start()까지 남아, 그 변화도 갚는다. 쓰기가 실패하면 PlanRoute가 다시 켠다.
    // 같은 측정 패스에서 줄이 적고 타임라인이 읽는 값이라 재구성을 일으키지 않게 상태로 두지 않는다.
    var dropResizePending: Boolean = false
    var timelineShiftPx: Int = 0

    var anytimeArea: Rect by mutableStateOf(Rect.Zero)

    fun start(
        block: TimelineBlock,
        blockRoot: Offset,
        blockSize: IntSize,
        fingerRoot: Offset,
        scroll: ScrollState,
        density: Density,
        fromAnytime: Boolean = false,
    ) {
        lifted = Lifted(block, blockRoot, blockSize, fingerRoot, scroll, scroll.value, density, fromAnytime)
        placedStartMinute = null
        this.fingerRoot = fingerRoot
        dropResizePending = false
    }

    fun moveTo(fingerRoot: Offset) {
        this.fingerRoot = fingerRoot
    }

    // 스크롤한 만큼도 끈 거리에 든다 — 손가락이 가만히 있어도 띠 자동 스크롤로 놓을 자리가 따라 움직인다.
    fun draggedPx(): Float {
        val lifted = checkNotNull(lifted)
        return (fingerRoot.y - lifted.startFinger.y) + (lifted.scroll.value - lifted.startScroll)
    }

    fun startMinute(): Int {
        val lifted = checkNotNull(lifted)
        return dropStartMinute(lifted.block.startMinute, draggedPx() / lifted.density.density)
    }

    fun drop(touchSlopPx: Float): DropTarget? {
        val lifted = lifted ?: return null
        return dropTarget(fingerRoot, viewport, anytimeArea, lifted.fromAnytime, abs(draggedPx()) > touchSlopPx, ::startMinute)
    }

    fun edge(bandPx: Float): Int = when {
        lifted == null || placedStartMinute != null || !viewport.contains(fingerRoot) -> 0
        fingerRoot.y < viewport.top + bandPx -> -1
        fingerRoot.y > viewport.bottom - bandPx -> 1
        else -> 0
    }

    fun place(minute: Int) {
        placedStartMinute = minute
    }

    fun clear() {
        lifted = null
        placedStartMinute = null
        fingerRoot = Offset.Zero
    }
}
