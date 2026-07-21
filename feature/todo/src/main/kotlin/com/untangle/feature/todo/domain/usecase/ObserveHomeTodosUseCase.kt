package com.untangle.feature.todo.domain.usecase

import com.untangle.feature.todo.domain.model.todo.TodoHome
import com.untangle.feature.todo.domain.repository.TodoRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import javax.inject.Inject

/**
 * Observes the home screen's two parent sections + each parent's subtasks (TEA-295, spec §3). The
 * join moved here from the repository in #108: it `combine`s the three raw streams (active parents /
 * done parents / the flat subtask stream) and attaches each parent's children by id — the
 * repository stays a thin stream-mapper. Groups the flat subtask stream once (`groupBy` parentId)
 * so both sections share the same lookup. The high→low active ordering is still the DAO's `CASE`;
 * presentation buckets [TodoHome.active] into the three importance sections. Testable without UI.
 */
internal class ObserveHomeTodosUseCase @Inject constructor(
    private val repository: TodoRepository,
) {
    operator fun invoke(): Flow<TodoHome> = combine(
        repository.observeActiveTasks(),
        repository.observeDoneTasks(),
        repository.observeSubtasks(),
    ) { active, done, subs ->
        val byParent = subs.groupBy { it.parentId }
        TodoHome(
            active = active.map { it.copy(subtasks = byParent[it.id].orEmpty()) },
            done = done.map { it.copy(subtasks = byParent[it.id].orEmpty()) },
        )
    }
}
