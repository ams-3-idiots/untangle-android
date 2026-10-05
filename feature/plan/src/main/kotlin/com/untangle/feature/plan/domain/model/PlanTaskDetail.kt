package com.untangle.feature.plan.domain.model

import java.time.Instant
import java.time.LocalDate

/**
 * @param plannedFor 부모 완료 전이의 날짜 조건이다.
 * @param remindAt 값만 담는다 — 알람 예약은 이 모듈 밖(`:notification`)이 `tasks` 변경을 관찰해 맞춘다.
 */
internal data class PlanTaskDetail(
    val id: String,
    val title: String,
    val memo: String?,
    val estimatedMinutes: Int?,
    val isDone: Boolean,
    val remindAt: Instant?,
    val plannedFor: LocalDate,
    val focusedSeconds: Int,
    val isSample: Boolean,
    val subtasks: List<PlanSubtask>,
)

internal data class PlanSubtask(
    val id: String,
    val title: String,
    val isDone: Boolean,
    val estimatedMinutes: Int?,
    val focusedSeconds: Int = 0,
    val completedAt: Instant? = null,
)
