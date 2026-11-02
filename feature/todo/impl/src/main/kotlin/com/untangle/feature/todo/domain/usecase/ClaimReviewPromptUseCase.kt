package com.untangle.feature.todo.domain.usecase

import com.untangle.feature.todo.domain.repository.TodoRepository
import javax.inject.Inject

internal class ClaimReviewPromptUseCase @Inject constructor(
    private val todoRepository: TodoRepository,
) {
    /**
     * 할 일을 완료한 날이 [REVIEW_COMPLETED_DAYS]일 이상이고 아직 청한 적이 없으면 `true`다.
     * `true`를 돌려주기 **전에** 마커를 박아 평생 한 번만 청한다.
     */
    suspend operator fun invoke(): Boolean {
        if (todoRepository.isReviewPrompted()) return false
        if (todoRepository.countCompletedDays() < REVIEW_COMPLETED_DAYS) return false
        todoRepository.markReviewPrompted()
        return true
    }
}

private const val REVIEW_COMPLETED_DAYS = 2
