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
 *
 * The `(id, isDone)` overload is the same rule for **subtask** rows (§4-B follow-up — the home
 * card's inline expand and the edit sheet's 하위 작업 list): children carry only a done flag in
 * the domain ([com.untangle.feature.todo.domain.model.Subtask]), and the parent's progress bar /
 * "↳ 다음" row refresh automatically through the Room Flow re-emission.
 */
internal class ToggleTodoUseCase @Inject constructor(
    private val repository: TodoRepository,
) {
    suspend operator fun invoke(todo: Todo) = invoke(todo.id, isDone = todo.status == TaskStatus.DONE)

    suspend operator fun invoke(id: Long, isDone: Boolean) =
        repository.setStatus(id, if (isDone) TaskStatus.ACTIVE else TaskStatus.DONE)
}
