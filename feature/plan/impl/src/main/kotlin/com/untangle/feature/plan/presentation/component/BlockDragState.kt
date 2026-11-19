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
import com.untangle.feature.plan.presentation.contract.moveStart
import com.untangle.feature.plan.presentation.util.DropTarget
import com.untangle.feature.plan.presentation.util.ResizeEdge
import com.untangle.feature.plan.presentation.util.ResizedBlock
import com.untangle.feature.plan.presentation.util.dropStartMinute
import com.untangle.feature.plan.presentation.util.dropTarget
import com.untangle.feature.plan.presentation.util.resizeBlock
import java.time.ZoneId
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
    ) {
        // 캘린더 일정은 언제든지 줄에 놓지 않는다 — 시각 없는 일정이 없다.
        val acceptsAnytime: Boolean get() = !fromAnytime && block.event == null
    }

    // block은 끌기를 시작한 순간 화면에 보인 블록이며, 새 시작·길이를 이 값에서 계산한다.
    class Resizing(
        val block: TimelineBlock,
        val edge: ResizeEdge,
        val startFingerY: Float,
        val scroll: ScrollState,
        val startScroll: Int,
        val density: Density,
    )

    // 끄는 중과 놓은 뒤(placedStartMinute != null) 모두 값이 있다.
    var lifted: Lifted? by mutableStateOf(null)
        private set

    var placedStartMinute: Int? by mutableStateOf(null)
        private set

    // 끄는 중과 놓은 뒤(placedResize != null) 모두 값이 있다.
    var resizing: Resizing? by mutableStateOf(null)
        private set

    var placedResize: ResizedBlock? by mutableStateOf(null)
        private set

    // 선택은 들기·조절이 끝나도 남는다. 지우는 쪽은 clearSelection뿐이다.
    var selectedId: String? by mutableStateOf(null)
        private set

    // 들기와 조절이 함께 쓴다. 둘은 동시에 진행하지 않는다.
    var fingerRoot: Offset by mutableStateOf(Offset.Zero)
        private set

    var viewport: Rect by mutableStateOf(Rect.Zero)

    var timelineScroll: ScrollState? = null

    // 놓은 뒤 처음 바뀐 언제든지 줄 높이만 타임라인 스크롤로 갚는다. 쓰기가 같은 프레임에 방출까지 마칠 수 있어 대기 값으로는 놓기를 가리지 못한다.
    // 높이가 안 바뀐 놓기(접힌 줄) 뒤에는 다음 높이 변화나 start()까지 남아, 그 변화도 갚는다. 쓰기가 실패하면 PlanRoute가 다시 켠다.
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

    // 놓은 뒤 State가 따라올 때까지의 래치(placedStartMinute·placedResize)는 진행 중이 아니다.
    val isGesturing: Boolean
        get() = (lifted != null && placedStartMinute == null) || (resizing != null && placedResize == null)

    fun moveTo(fingerRoot: Offset) {
        this.fingerRoot = fingerRoot
    }

    fun select(id: String) {
        selectedId = id
    }

    fun clearSelection() {
        selectedId = null
    }

    fun startResize(block: TimelineBlock, edge: ResizeEdge, fingerRoot: Offset, density: Density): Boolean {
        val scroll = timelineScroll
        if (scroll == null || isGesturing) return false
        resizing = Resizing(block, edge, fingerRoot.y, scroll, scroll.value, density)
        placedResize = null
        this.fingerRoot = fingerRoot
        return true
    }

    // 스크롤한 만큼도 끈 거리에 든다 — 손가락이 가만히 있어도 띠 자동 스크롤로 점이 따라 움직인다.
    fun resized(): ResizedBlock? {
        val resizing = resizing ?: return null
        val draggedPx = (fingerRoot.y - resizing.startFingerY) + (resizing.scroll.value - resizing.startScroll)
        return resizeBlock(
            edge = resizing.edge,
            startMinute = resizing.block.startMinute,
            blockMinutes = resizing.block.blockMinutes,
            draggedDp = draggedPx / resizing.density.density,
        )
    }

    fun resizedFor(id: String): ResizedBlock? {
        if (resizing?.block?.id != id) return null
        return placedResize ?: resized()
    }

    fun placeResize(resized: ResizedBlock) {
        placedResize = resized
    }

    fun clearResize(id: String? = null) {
        if (id != null && resizing?.block?.id != id) return
        resizing = null
        placedResize = null
    }

    // 스크롤한 만큼도 끈 거리에 든다 — 손가락이 가만히 있어도 띠 자동 스크롤로 놓을 자리가 따라 움직인다.
    fun draggedPx(): Float {
        val lifted = checkNotNull(lifted)
        return (fingerRoot.y - lifted.startFinger.y) + (lifted.scroll.value - lifted.startScroll)
    }

    private fun requestedStartMinute(): Int {
        val lifted = checkNotNull(lifted)
        return dropStartMinute(lifted.block.startMinute, draggedPx() / lifted.density.density)
    }

    fun startMinute(): Int {
        val lifted = checkNotNull(lifted)
        val minute = requestedStartMinute()
        val event = lifted.block.event?.event ?: return minute
        val zone = ZoneId.systemDefault()
        val start = event.moveStart(timeOf(minute), zone).atZone(zone)
        if (start.toLocalDate() != event.start.toLocalDate()) return minute
        return start.hour * 60 + start.minute
    }

    fun drop(touchSlopPx: Float): DropTarget? {
        val lifted = lifted ?: return null
        return dropTarget(fingerRoot, viewport, anytimeArea, lifted.acceptsAnytime, abs(draggedPx()) > touchSlopPx, ::requestedStartMinute)
    }

    fun edge(bandPx: Float): Int = when {
        !isGesturing || !viewport.contains(fingerRoot) -> 0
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
    }
}
