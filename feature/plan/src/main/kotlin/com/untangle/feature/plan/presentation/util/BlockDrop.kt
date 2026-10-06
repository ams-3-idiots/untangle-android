package com.untangle.feature.plan.presentation.util

import kotlin.math.max
import kotlin.math.roundToInt

private const val SNAP_MINUTES = 15

// 15분 단위로 맞춘 뒤 하루 안으로 자르므로 끝을 24:00에 맞춘 시작은 15의 배수가 아닐 수 있다.
internal fun dropStartMinute(startMinute: Int, lengthMinutes: Int, draggedDp: Float): Int {
    val snapped = ((startMinute + dpToMinutes(draggedDp)) / SNAP_MINUTES).roundToInt() * SNAP_MINUTES
    return snapped.coerceAtMost(max(0, MINUTES_PER_DAY - lengthMinutes)).coerceAtLeast(0)
}
