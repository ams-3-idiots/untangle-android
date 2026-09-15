package com.untangle.feature.todo.presentation.contract.state

import com.untangle.feature.todo.domain.model.todo.Todo
import com.untangle.feature.todo.domain.model.todo.TodoHome

internal data class TodoHomeUiState(
    val active: List<Todo> = emptyList(),
    val done: List<Todo> = emptyList(),
) {

    val items: List<Todo> get() = active + done

    val completedCount: Int get() = done.size

    val totalCount: Int get() = items.size

    val isEmpty: Boolean get() = active.isEmpty() && done.isEmpty()
}

internal fun TodoHome.toUiState(): TodoHomeUiState = TodoHomeUiState(active = active, done = done)
