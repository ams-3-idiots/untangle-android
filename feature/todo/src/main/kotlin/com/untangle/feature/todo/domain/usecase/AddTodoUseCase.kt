package com.untangle.feature.todo.domain.usecase

import com.untangle.feature.todo.domain.model.Importance
import com.untangle.feature.todo.domain.repository.TodoRepository
import javax.inject.Inject

/**
 * Manually adds a todo from the "할 일 입력" sheet (TEA-295, spec §2/§4). Importance defaults to
 * [Importance.MEDIUM] here — that "제목만 주면 중간" default is a feature decision (§2), kept out
 * of the repository/Entity (the Entity has no default). The title is trimmed defensively; the
 * blank case is already filtered by `UntangleInputBar` before it reaches here.
 */
internal class AddTodoUseCase @Inject constructor(
    private val repository: TodoRepository,
) {
    suspend operator fun invoke(title: String, estimatedMinutes: Int?) =
        repository.add(
            title = title.trim(),
            importance = Importance.MEDIUM,
            estimatedMinutes = estimatedMinutes,
        )
}
