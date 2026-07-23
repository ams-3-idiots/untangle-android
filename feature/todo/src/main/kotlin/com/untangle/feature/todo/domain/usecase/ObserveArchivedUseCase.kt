package com.untangle.feature.todo.domain.usecase

import com.untangle.feature.todo.domain.model.todo.Todo
import com.untangle.feature.todo.domain.repository.TodoRepository
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject

/** 보관함 목록 관찰 — 얇은 pass-through(쿼리·매핑은 repository 소관). */
internal class ObserveArchivedUseCase @Inject constructor(
    private val repository: TodoRepository,
) {
    operator fun invoke(): Flow<List<Todo>> = repository.observeArchived()
}
