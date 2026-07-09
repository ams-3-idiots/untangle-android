package com.untangle.feature.todo.domain.usecase

import com.untangle.feature.todo.domain.model.todo.TodoHome
import com.untangle.feature.todo.domain.repository.TodoRepository
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject

/**
 * Observes the home screen's three sections + subtask roll-ups (TEA-295, spec §3). Thin
 * pass-through: the sectioning + high→low ordering + progress join all happen in the
 * repository (DAO `combine`), so this use case just exposes the [TodoHome] stream — testable
 * without UI.
 */
internal class ObserveHomeTodosUseCase @Inject constructor(
    private val repository: TodoRepository,
) {
    operator fun invoke(): Flow<TodoHome> = repository.observeHome()
}
