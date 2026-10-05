package com.untangle.feature.plan.domain.timeline

private const val DEFAULT_BLOCK_MINUTES = 60

// 0분은 높이가 없는 블록이 되므로 상위의 0분은 "없음"으로 본다.
internal fun blockMinutes(estimatedMinutes: Int?, subtaskMinutesSum: Int): Int =
    estimatedMinutes?.takeIf { it > 0 }
        ?: subtaskMinutesSum.takeIf { it > 0 }
        ?: DEFAULT_BLOCK_MINUTES
