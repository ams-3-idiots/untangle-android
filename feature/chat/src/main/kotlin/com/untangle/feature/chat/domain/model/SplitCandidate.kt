package com.untangle.feature.chat.domain.model

import com.untangle.core.common.model.Importance

/**
 * One active top-level todo offered as a Split target (§5 (a)) — the real active-task list the
 * picker card renders (Figma `196:20213`: 체크박스 + 제목 + ⚑중요도 배지 + 🕐예상 시간). A lean
 * domain value: the Room [TaskEntity] it is mapped from never leaves `data/repository/`. The id is
 * the task's UUID string (#95). Feature-local, `internal` [#84].
 *
 * [importance]/[estimatedMinutes] feed the picker card's badge + time meta; both are best-effort
 * (a real todo may have neither set) — [importance] falls back to [Importance.MEDIUM] in the ACL,
 * [estimatedMinutes] is null when unknown (the time chip is then hidden).
 */
internal data class SplitCandidate(
    val id: String,
    val title: String,
    val importance: Importance,
    val estimatedMinutes: Int?,
)
