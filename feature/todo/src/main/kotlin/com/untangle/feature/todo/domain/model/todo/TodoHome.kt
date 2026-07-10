package com.untangle.feature.todo.domain.model.todo

/**
 * The home ("할 일") screen's data in one snapshot (TEA-295, spec §3): the repository builds it
 * by `combine`-ing the DAO's active/done streams and joining the subtask-progress aggregate.
 * [active] is already ordered importance high→low (DAO `CASE`); presentation then buckets it into
 * the three importance sections (지금/이어서/나중에 할 일, #99). [done] is the collapsed "완료"
 * section. Archived tasks are **no longer part of the home aggregate** — they live on the separate
 * 보관함 page ([com.untangle.feature.todo.domain.repository.TodoRepository.observeArchived], #99).
 */
internal data class TodoHome(
    val active: List<Todo> = emptyList(),
    val done: List<Todo> = emptyList(),
)
