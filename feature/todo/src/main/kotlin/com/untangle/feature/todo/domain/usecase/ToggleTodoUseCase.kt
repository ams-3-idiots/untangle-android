package com.untangle.feature.todo.domain.usecase

import com.untangle.feature.todo.domain.model.TaskStatus
import com.untangle.feature.todo.domain.model.Todo
import com.untangle.feature.todo.domain.repository.TodoRepository
import javax.inject.Inject

/**
 * Toggles a todo between [TaskStatus.ACTIVE] and [TaskStatus.DONE] (the card check-circle,
 * TEA-295): a done todo unchecks back to active (완료 섹션 복원, REQ-TD-3), anything else
 * completes. The persisted write re-emits through the observed Flow so the card moves between
 * sections offline-first.
 */
internal class ToggleTodoUseCase @Inject constructor(
    private val repository: TodoRepository,
) {
    suspend operator fun invoke(todo: Todo) {
        val next = if (todo.status == TaskStatus.DONE) TaskStatus.ACTIVE else TaskStatus.DONE
        repository.setStatus(todo.id, next)
    }
}
