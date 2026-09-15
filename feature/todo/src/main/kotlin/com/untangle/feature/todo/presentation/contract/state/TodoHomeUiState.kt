package com.untangle.feature.todo.presentation.contract.state

import com.untangle.feature.todo.domain.model.todo.Todo
import com.untangle.feature.todo.domain.model.todo.TodoHome

internal sealed interface TodoHomeUiState {

    data object Loading : TodoHomeUiState

    data object Empty : TodoHomeUiState

    data class Success(val active: List<Todo>, val done: List<Todo>) : TodoHomeUiState {

        val completedCount: Int get() = done.size

        val totalCount: Int get() = active.size + done.size
    }
}

internal fun TodoHome.toUiState(): TodoHomeUiState =
    if (active.isEmpty() && done.isEmpty()) {
        TodoHomeUiState.Empty
    } else {
        TodoHomeUiState.Success(active = active, done = done)
    }
