package com.untangle.feature.todo.domain.usecase

import com.untangle.feature.todo.domain.model.todo.Todo
import com.untangle.feature.todo.domain.repository.TodoRepository
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject

/**
 * Observes the 보관함 (archive) page's list of archived tasks (#99). Thin pass-through — the
 * archived query + Entity↔domain mapping live in the repository — so the ArchiveViewModel just
 * exposes the [Todo] stream. Restoring a card back to the active list goes through
 * [com.untangle.feature.todo.domain.repository.TodoRepository.setStatus] directly from the
 * ViewModel (the dedicated restore use case was removed in #108).
 */
internal class ObserveArchivedUseCase @Inject constructor(
    private val repository: TodoRepository,
) {
    operator fun invoke(): Flow<List<Todo>> = repository.observeArchived()
}
