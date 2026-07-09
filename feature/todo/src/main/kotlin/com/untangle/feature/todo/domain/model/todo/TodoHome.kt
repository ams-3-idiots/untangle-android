package com.untangle.feature.todo.domain.model.todo

/**
 * The home ("할 일") screen's data in one snapshot (TEA-295, spec §3): the three sections the
 * repository builds by `combine`-ing the DAO's active/done/archived streams and joining the
 * subtask-progress aggregate. [active] is already ordered importance high→low (DAO `CASE`);
 * [done] and [archived] are the collapsed secondary sections.
 */
internal data class TodoHome(
    val active: List<Todo> = emptyList(),
    val done: List<Todo> = emptyList(),
    val archived: List<Todo> = emptyList(),
)
