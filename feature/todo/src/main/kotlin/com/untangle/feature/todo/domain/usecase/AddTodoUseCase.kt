package com.untangle.feature.todo.domain.usecase

import com.untangle.feature.todo.domain.repository.TodoRepository
import javax.inject.Inject

/**
 * importance 파라미터가 없다 — 우선순위 UI가 없어 호출자가 표현할 수 없고 저장값은
 * [TodoRepository.add]가 고정한다. blank memo는 null로 정규화한다(빈 문자열 메모 금지).
 */
internal class AddTodoUseCase @Inject constructor(
    private val repository: TodoRepository,
) {
    suspend operator fun invoke(
        title: String,
        estimatedMinutes: Int?,
        memo: String? = null,
    ): String =
        repository.add(
            title = title.trim(),
            estimatedMinutes = estimatedMinutes,
            memo = memo?.trim()?.takeIf(String::isNotEmpty),
        )
}
