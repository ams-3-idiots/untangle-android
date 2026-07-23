package com.untangle.feature.todo.domain.usecase

import com.untangle.feature.todo.domain.repository.TodoRepository
import javax.inject.Inject

/**
 * 추가 시트의 수동 추가. importance 파라미터가 없다 — 우선순위 UI가 없어 호출자가 표현할 수 없고,
 * 저장값은 repository가 고정한다([TodoRepository.add]). memo는 trim 후 blank → null 정규화(빈 문자열
 * 메모 금지). 생성된 UUID id 반환 — [⋯] 핸드오프가 방금 넣은 할 일의 편집 시트를 곧장 연다.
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
