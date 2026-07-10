package com.untangle.feature.todo.domain.usecase

import com.untangle.feature.todo.domain.model.todo.TaskStatus
import com.untangle.feature.todo.domain.repository.TodoRepository
import javax.inject.Inject

/**
 * Restores an archived todo back to the active list (보관함 항목 탭 → 복원, REQ-ED-3, TEA-295):
 * sets it to [TaskStatus.ACTIVE]. The re-emit through the observed Flow moves the card from the
 * "보관함" section back into "할 일" offline-first.
 */
internal class RestoreTodoUseCase @Inject constructor(
    private val repository: TodoRepository,
) {
    suspend operator fun invoke(id: String) = repository.setStatus(id, TaskStatus.ACTIVE)
}
