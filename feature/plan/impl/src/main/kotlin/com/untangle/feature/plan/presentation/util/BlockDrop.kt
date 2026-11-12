package com.untangle.feature.plan.presentation.util

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import kotlin.math.roundToInt

internal const val SNAP_MINUTES = 15
internal const val LAST_START_MINUTE = MINUTES_PER_DAY - SNAP_MINUTES

internal fun snapMinute(minute: Float): Int = (minute / SNAP_MINUTES).roundToInt() * SNAP_MINUTES

// 시작만 하루 안에 둔다. 끝이 자정을 넘으면 다음 날 조각으로 이어 그려진다.
internal fun dropStartMinute(startMinute: Int, draggedDp: Float): Int =
    snapMinute(startMinute + dpToMinutes(draggedDp)).coerceIn(0, LAST_START_MINUTE)

internal sealed interface DropTarget {
    data class Timeline(val startMinute: Int) : DropTarget

    data object Anytime : DropTarget
}

internal fun dropTarget(
    finger: Offset,
    timeline: Rect,
    anytime: Rect,
    acceptsAnytime: Boolean,
    moved: Boolean,
    startMinute: () -> Int,
): DropTarget? = when {
    timeline.contains(finger) -> if (moved) DropTarget.Timeline(startMinute()) else null
    anytime.contains(finger) && acceptsAnytime -> DropTarget.Anytime
    else -> null
}

internal fun startMinuteAt(topInContentDp: Float): Int =
    dpToMinutes(topInContentDp - BLOCK_INSET_DP).roundToInt()
