package com.untangle.feature.todo.domain.usecase

import com.untangle.feature.todo.domain.model.todo.TaskStatus
import com.untangle.feature.todo.domain.repository.TodoRepository
import javax.inject.Inject

/**
 * Archives a todo (long-press options sheet → "보관", TEA-295): moves it to
 * [TaskStatus.ARCHIVED] so it leaves the active list and joins the collapsed "보관함" section.
 * Non-destructive — [RestoreTodoUseCase] brings it back (REQ-ED-3).
 */
internal class ArchiveTodoUseCase @Inject constructor(
    private val repository: TodoRepository,
) {
    suspend operator fun invoke(id: String) = repository.setStatus(id, TaskStatus.ARCHIVED)
}
