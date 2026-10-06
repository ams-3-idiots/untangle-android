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
import com.untangle.feature.plan.presentation.util.dropStartMinute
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
    )

    // 끄는 중과 놓은 뒤 모두 값이 있다 — 놓은 뒤에도 쓰기가 반영될 때까지 블록을 놓은 자리에 그린다.
    var lifted: Lifted? by mutableStateOf(null)
        private set

    // null이면 끄는 중, 값이면 놓았다.
    var placedStartMinute: Int? by mutableStateOf(null)
        private set

    var fingerRoot: Offset by mutableStateOf(Offset.Zero)
        private set

    var viewport: Rect by mutableStateOf(Rect.Zero)

    fun start(
        block: TimelineBlock,
        blockRoot: Offset,
        blockSize: IntSize,
        fingerRoot: Offset,
        scroll: ScrollState,
        density: Density,
    ) {
        lifted = Lifted(block, blockRoot, blockSize, fingerRoot, scroll, scroll.value, density)
        placedStartMinute = null
        this.fingerRoot = fingerRoot
    }

    fun moveTo(fingerRoot: Offset) {
        this.fingerRoot = fingerRoot
    }

    // 스크롤한 만큼도 끈 거리에 든다 — 손가락이 가만히 있어도 띠 자동 스크롤로 블록이 따라간다.
    fun draggedPx(): Float {
        val lifted = checkNotNull(lifted)
        return (fingerRoot.y - lifted.startFinger.y) + (lifted.scroll.value - lifted.startScroll)
    }

    fun startMinute(): Int {
        val lifted = checkNotNull(lifted)
        return dropStartMinute(lifted.block.startMinute, lifted.block.blockMinutes, draggedPx() / lifted.density.density)
    }

    fun dropMinute(touchSlopPx: Float): Int? =
        if (!viewport.contains(fingerRoot) || abs(draggedPx()) <= touchSlopPx) null else startMinute()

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
