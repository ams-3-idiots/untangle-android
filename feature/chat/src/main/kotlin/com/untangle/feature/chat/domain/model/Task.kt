package com.untangle.feature.chat.domain.model

import com.untangle.core.common.model.Importance

/**
 * One AI-proposed task — 서버 `TaskDraft` DTO의 ACL 출력. **8필드 전부를 받는다** — 매퍼에서 필드를
 * 떨구면 AI가 준 값이 저장 컬럼에 닿지 못하고 사라진다. UI 노출은 estimate/memo/importance뿐:
 * due/reminder/excerpt는 편집(`CardDraft`) 대상이 아닌 **서버 메타데이터**로 카드 원본에 실려
 * 담기까지 그대로 전달된다.
 *
 * @param dueDate 마감일 `'YYYY-MM-DD'`(로컬 벽시계) — 배정일(`planned_for`)과 **다른 축**.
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
