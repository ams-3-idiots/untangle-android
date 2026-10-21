package com.untangle.feature.todo.domain.usecase

import com.untangle.feature.todo.domain.model.TaskStatus
import com.untangle.feature.todo.domain.model.Todo
import com.untangle.feature.todo.domain.repository.TodoRepository
import javax.inject.Inject

internal class ToggleTodoUseCase @Inject constructor(
    private val repository: TodoRepository,
) {
    suspend operator fun invoke(todo: Todo): String? = invoke(todo.id, currentlyDone = todo.status == TaskStatus.DONE)

    /**
     * 도메인에 done 플래그만 있는 하위작업 행용 오버로드 — [currentlyDone]은 "지금 DONE인가".
     * 반환은 이 완료로 함께 완료된 부모의 id(없으면 null) — 호출자가 부모의 완료 이벤트를 찍는다.
     */
    suspend operator fun invoke(id: String, currentlyDone: Boolean): String? =
        repository.setStatus(id, if (currentlyDone) TaskStatus.ACTIVE else TaskStatus.DONE)
}
