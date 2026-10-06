package com.untangle.feature.plan.presentation.contract.state

import com.untangle.feature.plan.domain.model.PlanTask
import java.time.LocalDate

private const val MIN_REMAINING_FOR_TOGGLE = 2

/** 접힘은 남은 할 일이 둘 이상일 때만 적용된다. 저장값은 그대로 두고 표시에서만 무시한다. */
internal data class AnytimeUiState(
    val tasks: List<PlanTask>,
    val remainingCount: Int,
    val showsToggle: Boolean,
    val isCollapsed: Boolean,
)

/** [day]에 배정된 시작 시각 없는 상위 할 일만 담는다. 하나도 없으면 null. */
internal fun anytimeUiState(
    day: LocalDate,
    tasks: List<PlanTask>,
    storedCollapsed: Boolean,
): AnytimeUiState? {
    val anytimeTasks = tasks.filter { it.plannedFor == day && it.startTime == null }
    if (anytimeTasks.isEmpty()) return null
    val remaining = anytimeTasks.count { !it.isDone }
    val showsToggle = remaining >= MIN_REMAINING_FOR_TOGGLE
    return AnytimeUiState(
        tasks = anytimeTasks,
        remainingCount = remaining,
        showsToggle = showsToggle,
        isCollapsed = storedCollapsed && showsToggle,
    )
}
