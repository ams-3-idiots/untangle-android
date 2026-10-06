package com.untangle.feature.plan.presentation.contract.state

import com.untangle.feature.plan.domain.model.PlanTask
import java.time.LocalDate

private const val MIN_REMAINING_FOR_TOGGLE = 2

internal data class AnytimeUiState(
    val tasks: List<PlanTask>,
    val remainingCount: Int,
    val showsToggle: Boolean,
    val isCollapsed: Boolean,
)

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
