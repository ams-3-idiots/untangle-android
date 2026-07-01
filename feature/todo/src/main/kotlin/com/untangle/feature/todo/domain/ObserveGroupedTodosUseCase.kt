package com.untangle.feature.todo.domain

import com.untangle.core.model.Priority
import com.untangle.core.model.Todo
import com.untangle.feature.todo.data.TodoRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject

/**
 * Groups the observed todos into the four Today (오늘) sections, keyed by [Priority] in
 * declaration order (P1 -> P4). Iterating [Priority.entries] into a [LinkedHashMap]
 * (via `associateWith`) preserves that top-to-bottom section order; a section with no
 * todos maps to an empty list, and the screen simply skips it.
 *
 * Pure orchestration over the feature's [TodoRepository] — testable without UI.
 */
internal class ObserveGroupedTodosUseCase @Inject constructor(
    private val repository: TodoRepository,
) {
    operator fun invoke(): Flow<Map<Priority, List<Todo>>> =
        repository.observeTodos().map { todos ->
            Priority.entries.associateWith { priority ->
                todos.filter { it.priority == priority }
            }
        }
}
