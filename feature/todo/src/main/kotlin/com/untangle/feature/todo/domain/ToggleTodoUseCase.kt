package com.untangle.feature.todo.domain

import com.untangle.feature.todo.data.TodoRepository
import javax.inject.Inject

/**
 * Checks / unchecks a todo. Thin pass-through to [TodoRepository]; the persisted write
 * re-emits through the observed Flow so the screen updates offline-first.
 */
internal class ToggleTodoUseCase @Inject constructor(
    private val repository: TodoRepository,
) {
    suspend operator fun invoke(id: Long, done: Boolean) = repository.toggleDone(id, done)
}
