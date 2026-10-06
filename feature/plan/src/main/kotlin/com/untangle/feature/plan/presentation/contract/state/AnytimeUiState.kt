package com.untangle.feature.plan.presentation.contract.state

import com.untangle.feature.plan.domain.model.PlanTask
import java.time.LocalDate

// 완료 카드도 접을 수 있어야 하므로 남은 수가 아니라 카드 수로 정한다.
private const val MIN_CARDS_FOR_TOGGLE = 2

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
    val showsToggle = anytimeTasks.size >= MIN_CARDS_FOR_TOGGLE
    return AnytimeUiState(
        tasks = anytimeTasks,
        remainingCount = anytimeTasks.count { !it.isDone },
        showsToggle = showsToggle,
        isCollapsed = storedCollapsed && showsToggle,
    )
}
