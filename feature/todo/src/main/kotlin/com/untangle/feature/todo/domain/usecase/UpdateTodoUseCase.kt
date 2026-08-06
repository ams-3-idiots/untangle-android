package com.untangle.feature.todo.domain.usecase

import com.untangle.feature.todo.domain.repository.TodoRepository
import javax.inject.Inject

/**
 * 빈 제목은 저장하지 않는다(지우던 중에도 마지막 이름을 유지). blank memo는 null로 정규화한다.
 */
internal class UpdateTodoUseCase @Inject constructor(
    private val repository: TodoRepository,
) {
    suspend operator fun invoke(
        id: String,
        title: String,
        memo: String?,
        estimatedMinutes: Int?,
    ) {
        val trimmedTitle = title.trim()
        if (trimmedTitle.isEmpty()) return
        repository.updateDetails(
            id = id,
            title = trimmedTitle,
            memo = memo?.trim()?.takeIf(String::isNotEmpty),
            estimatedMinutes = estimatedMinutes,
        )
    }
}
