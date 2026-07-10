package com.untangle.feature.chat.domain.model

/**
 * One active top-level todo offered as a Split target (§5 (a)) — the real active-task list the
 * picker renders above the input bar. A lean domain value (id + title only): the Room [TaskEntity]
 * it is mapped from never leaves `data/repository/`. The id is the task's UUID string (#95).
 * Feature-local, `internal` [#84].
 */
internal data class SplitCandidate(
    val id: String,
    val title: String,
)
