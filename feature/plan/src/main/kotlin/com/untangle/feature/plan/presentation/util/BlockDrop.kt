package com.untangle.feature.plan.presentation.util

import kotlin.math.roundToInt

private const val SNAP_MINUTES = 15

// 시작만 하루 안에 둔다. 끝이 자정을 넘으면 다음 날 조각으로 이어 그려진다.
internal fun dropStartMinute(startMinute: Int, draggedDp: Float): Int {
    val snapped = ((startMinute + dpToMinutes(draggedDp)) / SNAP_MINUTES).roundToInt() * SNAP_MINUTES
    return snapped.coerceIn(0, MINUTES_PER_DAY - SNAP_MINUTES)
}
