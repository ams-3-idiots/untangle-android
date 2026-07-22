package com.untangle.feature.todo.domain.usecase

import com.untangle.feature.todo.domain.repository.TodoRepository
import javax.inject.Inject

/**
 * Adds a subtask under [parentId] from the edit sheet's [+ 하위 작업 추가] input (§4-B follow-up):
 * an immediate Room insert (§2 zero-latency grammar) — the home card's "n/m" roll-up and the
 * expanded list refresh through the observed Flow re-emitting.
 *
 * Kept as its own use case (instead of widening [AddTodoUseCase]) so "새 할 일" and "하위 작업"
 * stay distinct domain actions: a subtask is a check-off step — never with its own estimate —
 * while the manual-add sheet's estimate presets stay a top-level-only affordance. Importance is not
 * passed by anyone since #138 (우선순위 UI 은퇴): the repository fixes the stored value.
 */
internal class AddSubtaskUseCase @Inject constructor(
    private val repository: TodoRepository,
) {
    suspend operator fun invoke(parentId: String, title: String) {
        repository.add(
            title = title.trim(),
            estimatedMinutes = null,
            parentId = parentId,
        )
    }
}
