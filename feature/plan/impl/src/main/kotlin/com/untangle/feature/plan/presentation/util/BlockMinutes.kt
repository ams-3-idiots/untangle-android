package com.untangle.feature.plan.presentation.util

// `feature:widget` 의 캘린더 하루 위젯이 같은 계산의 사본으로 끝 시각을 잰다 — 바꾸면 그쪽도 맞춘다.
internal const val DEFAULT_BLOCK_MINUTES = 60

// 0분은 높이가 없는 블록이 되므로 상위 값과 하위 합의 0은 모두 "없음"으로 보고 다음 후보로 넘긴다.
internal fun blockMinutes(estimatedMinutes: Int?, subtaskMinutesSum: Int): Int =
    estimatedMinutes?.takeIf { it > 0 }
        ?: subtaskMinutesSum.takeIf { it > 0 }
        ?: DEFAULT_BLOCK_MINUTES
