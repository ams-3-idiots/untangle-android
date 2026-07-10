package com.untangle.feature.todo.domain.usecase

import com.untangle.feature.todo.domain.model.todo.TaskStatus
import com.untangle.feature.todo.domain.model.todo.Todo
import com.untangle.feature.todo.domain.repository.TodoRepository
import javax.inject.Inject

/**
 * Toggles a todo between [TaskStatus.ACTIVE] and [TaskStatus.DONE] (the card check-circle,
 * TEA-295): a done todo unchecks back to active (완료 섹션 복원, REQ-TD-3), anything else
 * completes. The persisted write re-emits through the observed Flow so the card moves between
 * sections offline-first.
 *
 * The `(id, currentlyDone)` overload is the same rule for **subtask** rows (§4-B follow-up — the
 * home card's inline expand and the edit sheet's 하위 작업 list): children carry only a done flag
 * in the domain ([com.untangle.feature.todo.domain.model.todo.Subtask]), and the parent's progress
 * bar / "↳ 다음" row refresh automatically through the Room Flow re-emission.
 */
internal class ToggleTodoUseCase @Inject constructor(
    private val repository: TodoRepository,
) {
    suspend operator fun invoke(todo: Todo) = invoke(todo.id, currentlyDone = todo.status == TaskStatus.DONE)

    /**
     * Flips the row's current completion state: [currentlyDone] `true` means the row is DONE now,
     * so this sets it back to [TaskStatus.ACTIVE]; otherwise it completes the row ([TaskStatus.DONE]).
     */
    suspend operator fun invoke(id: String, currentlyDone: Boolean) =
        repository.setStatus(id, if (currentlyDone) TaskStatus.ACTIVE else TaskStatus.DONE)
}
