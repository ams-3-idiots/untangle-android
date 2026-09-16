package com.untangle.core.common.time

/** 누적 집중 초를 표시 단위로 쪼갠 값. 60분 미만이면 [hours]가 0이다. */
data class FocusedTime(val hours: Int, val minutes: Int)

/**
 * 나머지 초는 버린다 — 아직 채우지 않은 1분을 채웠다고 말하지 않기 위해서다.
 * 1분을 채우지 못한 누적은 `null`이고, 그 자리에는 아무 문구도 그리지 않는다.
 */
fun focusedTimeOrNull(seconds: Int): FocusedTime? {
    val total = seconds / 60
    if (total <= 0) return null
    return FocusedTime(hours = total / 60, minutes = total % 60)
}
