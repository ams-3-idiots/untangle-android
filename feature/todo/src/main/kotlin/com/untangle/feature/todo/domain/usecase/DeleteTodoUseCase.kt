package com.untangle.feature.todo.domain.usecase

import com.untangle.feature.todo.domain.repository.TodoRepository
import javax.inject.Inject

/**
 * Removes a todo — a soft delete (#95, `deleted_at` stamped by the repository; the row is kept
 * and filtered out of every read). Thin pass-through to [TodoRepository]; the delete re-emits
 * through the observed Flow so the row disappears offline-first.
 */
internal class DeleteTodoUseCase @Inject constructor(
    private val repository: TodoRepository,
) {
    suspend operator fun invoke(id: String) = repository.delete(id)
}
