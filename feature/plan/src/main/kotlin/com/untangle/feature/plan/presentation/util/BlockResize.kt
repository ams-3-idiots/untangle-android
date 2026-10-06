package com.untangle.feature.plan.presentation.util

import kotlin.math.min

internal enum class ResizeEdge { Top, Bottom }

internal data class ResizedBlock(val startMinute: Int, val endMinute: Int) {
    val minutes: Int get() = endMinute - startMinute
}

// 자정을 넘는 블록은 하루 축에 끝이 없으므로 위쪽 점만 있다.
internal fun hasBottomHandle(startMinute: Int, blockMinutes: Int): Boolean =
    startMinute + blockMinutes <= MINUTES_PER_DAY

// 끄는 점만 15분에 맞추고 끌지 않은 쪽은 그대로 둔다. 축 경계가 최소 길이보다 우선한다.
internal fun resizeBlock(
    edge: ResizeEdge,
    startMinute: Int,
    blockMinutes: Int,
    draggedDp: Float,
): ResizedBlock {
    val end = startMinute + blockMinutes
    return when (edge) {
        ResizeEdge.Top -> ResizedBlock(
            startMinute = snapMinute(startMinute + dpToMinutes(draggedDp))
                .coerceAtMost(min(end - SNAP_MINUTES, LAST_START_MINUTE))
                .coerceAtLeast(0),
            endMinute = end,
        )
        ResizeEdge.Bottom -> ResizedBlock(
            startMinute = startMinute,
            endMinute = snapMinute(end + dpToMinutes(draggedDp))
                .coerceAtLeast(startMinute + SNAP_MINUTES)
                .coerceAtMost(MINUTES_PER_DAY),
        )
    }
}
