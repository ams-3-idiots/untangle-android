package com.untangle.feature.todo.domain.usecase

import com.untangle.feature.todo.domain.model.todo.Todo
import com.untangle.feature.todo.domain.repository.TodoRepository
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject

internal class ObserveArchivedUseCase @Inject constructor(
    private val repository: TodoRepository,
) {
    operator fun invoke(): Flow<List<Todo>> = repository.observeArchived()
}
