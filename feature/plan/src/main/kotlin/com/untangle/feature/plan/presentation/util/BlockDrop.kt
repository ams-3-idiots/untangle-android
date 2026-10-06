package com.untangle.feature.plan.presentation.util

import kotlin.math.max
import kotlin.math.roundToInt

private const val SNAP_MINUTES = 15

internal fun dropStartMinute(startMinute: Int, lengthMinutes: Int, draggedDp: Float): Int {
    val snapped = ((startMinute + dpToMinutes(draggedDp)) / SNAP_MINUTES).roundToInt() * SNAP_MINUTES
    return snapped.coerceAtMost(max(0, MINUTES_PER_DAY - lengthMinutes)).coerceAtLeast(0)
}
