package com.untangle.feature.plan.domain.model

import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime

internal data class PlanTask(
    val id: String,
    val title: String,
    val plannedFor: LocalDate,
    val startTime: LocalTime?,
    val remindAt: Instant?,
    val estimatedMinutes: Int?,
    val subtaskMinutesSum: Int,
    val isSample: Boolean,
    // 고정 폭 UTC ISO 문자열이라 사전순이 곧 만든 순서다.
    val createdAt: String,
    // null = 끌어 놓은 적이 없다. createdAt과 같은 형식이라 문자열 그대로 비교한다.
    val droppedAt: String?,
    val isDone: Boolean,
    val importance: Int?,
    val sortOrder: Long,
    // 저장된 sort_order 순이다.
    val subtasks: List<PlanSubtask>,
) {
    val subtaskCount: Int get() = subtasks.size
    val completedSubtaskCount: Int get() = subtasks.count { it.isDone }
}
