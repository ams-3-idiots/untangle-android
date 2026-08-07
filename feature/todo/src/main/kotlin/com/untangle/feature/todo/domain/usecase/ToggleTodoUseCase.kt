package com.untangle.feature.todo.domain.usecase

import com.untangle.feature.todo.domain.model.todo.TaskStatus
import com.untangle.feature.todo.domain.model.todo.Todo
import com.untangle.feature.todo.domain.repository.TodoRepository
import javax.inject.Inject

internal class ToggleTodoUseCase @Inject constructor(
    private val repository: TodoRepository,
) {
    suspend operator fun invoke(todo: Todo) = invoke(todo.id, currentlyDone = todo.status == TaskStatus.DONE)

    /** 도메인에 done 플래그만 있는 하위작업 행용 오버로드 — [currentlyDone]은 "지금 DONE인가". */
    suspend operator fun invoke(id: String, currentlyDone: Boolean) =
        repository.setStatus(id, if (currentlyDone) TaskStatus.ACTIVE else TaskStatus.DONE)
}
