package com.untangle.feature.todo.domain.usecase

import com.untangle.feature.todo.domain.repository.TodoRepository
import javax.inject.Inject

/**
 * Removes a todo. Thin pass-through to [TodoRepository]; the delete re-emits through the
 * observed Flow so the row disappears offline-first.
 */
internal class DeleteTodoUseCase @Inject constructor(
    private val repository: TodoRepository,
) {
    suspend operator fun invoke(id: Long) = repository.delete(id)
}
