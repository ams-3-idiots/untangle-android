package com.untangle.feature.todo.domain.usecase

import com.untangle.feature.todo.domain.repository.TodoRepository
import javax.inject.Inject

/**
 * [parentId] 아래 하위작업 즉시 insert. [AddTodoUseCase]를 넓히지 않고 별도 UseCase로 두는 이유:
 * "새 할 일"과 "하위 작업"은 다른 도메인 행위다 — 하위작업은 체크오프 스텝이라 자기 estimate 없이
 * 들어가고, 시간 프리셋은 최상위 전용 어포던스로 남는다.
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
