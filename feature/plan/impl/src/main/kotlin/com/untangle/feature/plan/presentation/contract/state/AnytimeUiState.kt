package com.untangle.feature.plan.presentation.contract.state

import com.untangle.feature.plan.domain.model.PlanCalendarEvent
import com.untangle.feature.plan.domain.model.PlanTask
import com.untangle.feature.plan.presentation.util.isAllDayOn
import java.time.LocalDate

// 완료 카드도 접을 수 있어야 하므로 남은 수가 아니라 카드 수로 정한다.
private const val MIN_CARDS_FOR_TOGGLE = 2

internal data class AnytimeUiState(
    val events: List<PlanCalendarEvent>,
    val tasks: List<PlanTask>,
    val remainingCount: Int,
    val showsToggle: Boolean,
    val isCollapsed: Boolean,
)

internal fun PlanTask.isAnytimeOn(day: LocalDate): Boolean = plannedFor == day && startTime == null

// 시각 없는 미완료 할 일은 목록 보기에서 끌어 놓은 sort_order 하나로 놓는다 — 알림·중요도로 다시 정렬하면 놓은 자리가
// 되돌아간다. 언제든지 줄과 목록 아무 때나 섹션이 함께 쓴다.
internal val anytimeOrder: Comparator<PlanTask> = compareBy<PlanTask> { it.sortOrder }.thenBy { it.id }

internal fun anytimeUiState(
    day: LocalDate,
    tasks: List<PlanTask>,
    events: List<PlanCalendarEvent>,
    storedCollapsed: Boolean,
): AnytimeUiState {
    val allDayEvents = events.filter { it.isAllDayOn(day) }
    val (done, active) = tasks.filter { it.isAnytimeOn(day) }.partition { it.isDone }
    val anytimeTasks = active.sortedWith(anytimeOrder) + done
    val showsToggle = allDayEvents.size + anytimeTasks.size >= MIN_CARDS_FOR_TOGGLE
    return AnytimeUiState(
        events = allDayEvents,
        tasks = anytimeTasks,
        remainingCount = anytimeTasks.count { !it.isDone },
        showsToggle = showsToggle,
        isCollapsed = storedCollapsed && showsToggle,
    )
}
