package com.untangle.feature.todo.domain.usecase

import com.untangle.feature.todo.domain.model.todo.Importance
import com.untangle.feature.todo.domain.repository.TodoRepository
import javax.inject.Inject

/**
 * Manually adds a todo from the "할 일 입력" sheet (TEA-295, spec §2/§4/§4-C ③). [importance]
 * defaults to [Importance.MEDIUM] — that "제목만 주면 중간" default is a feature decision (§2),
 * kept out of the repository/Entity (the Entity has no default); the add sheet's 우선순위 picker
 * (§4-C ③) now overrides it. The title is trimmed defensively; the blank case is already filtered
 * by `UntangleInputBar` before it reaches here. An optional [memo] is normalised the same way
 * [UpdateTodoUseCase] does — trimmed, and a blank memo stored as `null` (no empty-string memos).
 *
 * Returns the new row's generated UUID id (#95) so the add sheet's [⋯] handoff can immediately
 * open the edit sheet for the just-inserted todo (§4-C ③).
 */
internal class AddTodoUseCase @Inject constructor(
    private val repository: TodoRepository,
) {
    suspend operator fun invoke(
        title: String,
        importance: Importance = Importance.MEDIUM,
        estimatedMinutes: Int?,
        memo: String? = null,
    ): String =
        repository.add(
            title = title.trim(),
            importance = importance,
            estimatedMinutes = estimatedMinutes,
            memo = memo?.trim()?.takeIf(String::isNotEmpty),
        )
}
