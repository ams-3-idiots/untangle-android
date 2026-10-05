package com.untangle.feature.todo.domain.model

import java.time.Instant
import java.time.LocalDate

/**
 * @param subtasks 완료 포함 자식 행 — `data/`는 빈 리스트로 매핑하고 Repository가 붙인다.
 * @param remindAt 사용자가 정한 알림 시각, null = 알림 없음. 값만 담는다 — 알람 예약은 이 모듈
 *   밖(`:notification`)이 `tasks` 변경을 관찰해 스스로 맞춘다.
 */
internal data class Todo(
    val id: String,
    val title: String,
    val status: TaskStatus,
    val estimatedMinutes: Int?,
    val memo: String?,
    val remindAt: Instant?,
    val subtasks: List<Subtask>,
    val focusedSeconds: Int = 0,
    val completedAt: Instant? = null,
    val isSample: Boolean = false,
    val plannedFor: LocalDate? = null,
)
