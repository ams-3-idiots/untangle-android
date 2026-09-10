package com.untangle.feature.todo.domain.usecase

import com.untangle.core.common.time.logicalToday
import com.untangle.feature.todo.domain.repository.FeedbackRepository
import java.time.LocalDate
import javax.inject.Inject

internal class ConsiderFeedbackPromptUseCase @Inject constructor(
    private val feedback: FeedbackRepository,
) {
    /**
     * 방금 생성이 그날 첫 생성이고 다른 날짜의 생성이 있을 때만 `true` — `true`를 돌려주기 **전에**
     * 마커를 박는다(띄운 뒤 프로세스가 죽어도 "청했다"로 센다).
     */
    suspend operator fun invoke(today: LocalDate = logicalToday()): Boolean {
        val days = feedback.createdDays()
        if (days.count { it == today } != 1 || days.toSet().size < 2) return false
        if (!feedback.isPromptAllowed(today)) return false
        feedback.markPrompted(today)
        return true
    }
}
