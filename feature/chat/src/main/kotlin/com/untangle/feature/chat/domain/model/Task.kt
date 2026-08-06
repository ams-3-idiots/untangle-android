package com.untangle.feature.chat.domain.model

import com.untangle.core.common.model.Importance

/**
 * 서버 `TaskDraft`의 8필드 전부를 받는다 — 매퍼에서 떨구면 AI가 준 값이 저장 컬럼에 닿지 못한다.
 *
 * @param dueDate 마감일 `'YYYY-MM-DD'`(로컬 벽시계) — 배정일 `planned_for`와 다른 축.
 * @param dueTime 마감 시각 `'HH:MM'` — [dueDate]가 있을 때만 의미가 있다.
 */
internal data class Task(
    val title: String,
    val memo: String?,
    val importance: Importance,
    val estimatedMinutes: Int?,
    val dueDate: String?,
    val dueTime: String?,
    val reminderMinutesBefore: Int?,
    val sourceExcerpt: String?,
)
