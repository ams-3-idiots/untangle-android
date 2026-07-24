package com.untangle.feature.todo.domain.usecase

import com.untangle.feature.todo.domain.repository.TodoRepository
import javax.inject.Inject

/**
 * 편집 시트 필드 변경 즉시 저장 — title/memo/estimatedMinutes만의 부분 업데이트(status·importance·
 * sourceExcerpt·parentId는 repository seam이 보존). 여기 두는 피처 규칙: 빈 제목은 저장하지 않고
 * (지우던 중에도 마지막 이름 유지), blank memo는 null 정규화(빈 문자열 메모 금지).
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
