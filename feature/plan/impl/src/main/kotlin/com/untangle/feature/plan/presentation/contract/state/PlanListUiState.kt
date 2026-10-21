package com.untangle.feature.plan.presentation.contract.state

import com.untangle.feature.plan.domain.model.PlanListSection
import com.untangle.feature.plan.domain.model.PlanSubtask
import com.untangle.feature.plan.domain.model.PlanTask
import com.untangle.feature.plan.presentation.util.blockMinutes
import com.untangle.feature.plan.presentation.util.isPlacedOn
import java.time.LocalDate
import java.time.LocalTime

internal data class PlanListUiState(
    val anytime: List<PlanListCard>,
    val planned: List<PlanListCard>,
    val done: List<PlanListCard>,
    val collapsedSections: Set<PlanListSection>,
    val completingSubtaskIds: Set<String> = emptySet(),
) {
    // 빈 섹션은 머리줄까지 숨긴다.
    val sections: List<PlanListSectionUiState>
        get() = listOf(
            PlanListSection.ANYTIME to anytime,
            PlanListSection.PLANNED to planned,
            PlanListSection.DONE to done,
        )
            .filter { (_, cards) -> cards.isNotEmpty() }
            .map { (section, cards) -> PlanListSectionUiState(section, cards, isCollapsed = section in collapsedSections) }

    // 섹션이 접혀 있어도 할 일이 하나라도 있으면 빈 날이 아니다.
    val isEmptyDay: Boolean get() = anytime.isEmpty() && planned.isEmpty() && done.isEmpty()
}

internal data class PlanListSectionUiState(
    val section: PlanListSection,
    val cards: List<PlanListCard>,
    val isCollapsed: Boolean,
)

internal data class PlanListCard(
    val task: PlanTask,
    val timeRange: ClockRange?,
    val progress: SubtaskProgress?,
    val remainingSubtasks: List<PlanSubtask>,
    val isExpanded: Boolean,
)

// 자정을 넘기면 end가 start보다 이르다 — 다음 날의 시각이다.
internal data class ClockRange(val start: LocalTime, val end: LocalTime)

internal data class SubtaskProgress(val completed: Int, val total: Int)

// 아무 때나·완료됨은 toPlanTasks()가 낸 순서(언제든지 줄과 같은 순서·최근에 끝낸 순)를 그대로 쓴다.
internal fun planListUiState(
    day: LocalDate,
    tasks: List<PlanTask>,
    collapsedSections: Set<PlanListSection>,
    expandedTaskIds: Set<String>,
    completingSubtaskIds: Set<String> = emptySet(),
): PlanListUiState {
    val shown = tasks.filter { it.isAnytimeOn(day) || it.isPlacedOn(day) }
    val (done, remaining) = shown.partition { it.isDone }
    val (anytime, planned) = remaining.partition { it.startTime == null }
    return PlanListUiState(
        anytime = anytime.map { it.toListCard(expandedTaskIds) },
        planned = planned.sortedWith(plannedOrder(day)).map { it.toListCard(expandedTaskIds) },
        done = done.map { it.toListCard(expandedTaskIds) },
        collapsedSections = collapsedSections,
        completingSubtaskIds = completingSubtaskIds,
    )
}

// 전날에서 넘어온 할 일이 먼저다. 알림 시각은 순서에 넣지 않는다.
private fun plannedOrder(day: LocalDate): Comparator<PlanTask> =
    compareBy<PlanTask> { it.plannedFor == day }
        .thenBy { it.startTime }
        .thenBy(nullsLast()) { it.importance }
        .thenBy { it.sortOrder }
        .thenBy { it.id }

// 완료한 카드는 진행 숫자를 싣지 않고 펼치지 않는다 — 저장소가 완료된 id를 집합에서 빼기 전의 방출에서도 접혀 있다.
private fun PlanTask.toListCard(expandedTaskIds: Set<String>): PlanListCard = PlanListCard(
    task = this,
    timeRange = startTime?.let { start ->
        ClockRange(start, start.plusMinutes(blockMinutes(estimatedMinutes, subtaskMinutesSum).toLong()))
    },
    progress = if (subtaskCount > 0 && !isDone) SubtaskProgress(completedSubtaskCount, subtaskCount) else null,
    remainingSubtasks = subtasks.filterNot { it.isDone },
    isExpanded = !isDone && id in expandedTaskIds,
)
