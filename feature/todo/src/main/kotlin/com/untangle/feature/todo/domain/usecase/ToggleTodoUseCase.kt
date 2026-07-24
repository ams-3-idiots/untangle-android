package com.untangle.feature.todo.domain.usecase

import com.untangle.core.common.model.TaskStatus
import com.untangle.feature.todo.domain.model.todo.Todo
import com.untangle.feature.todo.domain.repository.TodoRepository
import javax.inject.Inject

/**
 * 체크 토글: DONE이면 ACTIVE로 복원, 아니면 완료. `(id, currentlyDone)` 오버로드는 도메인에 done
 * 플래그만 있는 하위작업 행용 — 같은 규칙이다.
 */
internal class ToggleTodoUseCase @Inject constructor(
    private val repository: TodoRepository,
) {
    suspend operator fun invoke(todo: Todo) = invoke(todo.id, currentlyDone = todo.status == TaskStatus.DONE)

    /** [currentlyDone] = 지금 DONE인가 — `true`면 ACTIVE로 복원, `false`면 완료. */
    suspend operator fun invoke(id: String, currentlyDone: Boolean) =
        repository.setStatus(id, if (currentlyDone) TaskStatus.ACTIVE else TaskStatus.DONE)
}
