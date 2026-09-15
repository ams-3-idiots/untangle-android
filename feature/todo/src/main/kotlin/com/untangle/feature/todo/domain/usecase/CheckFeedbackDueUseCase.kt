package com.untangle.feature.todo.domain.usecase

import com.untangle.core.common.time.logicalToday
import com.untangle.feature.todo.domain.repository.FeedbackRepository
import java.time.LocalDate
import javax.inject.Inject

internal class CheckFeedbackDueUseCase @Inject constructor(
    private val feedback: FeedbackRepository,
) {
    /**
     * 이름과 달리 조회 전용이 아니다 — `true`를 돌려주기 **전에** 마커를 박는다(띄운 뒤 프로세스가
     * 죽어도 "청했다"로 센다). 오늘 적은 할 일이 있고 다른 날짜에도 적은 적이 있을 때만 `true`다.
     *
     * 몇 번째 생성인지는 보지 않는다: 브레인덤프는 한 번의 저장으로 여러 할 일을 쓰고, 노출 횟수는
     * 마커가 평생 2회로 묶으므로 순번을 세면 걸러지는 것이 사용자뿐이다.
     */
    suspend operator fun invoke(today: LocalDate = logicalToday()): Boolean {
        // 허용 여부를 먼저 본다 — 판정이 끝난 뒤의 호출이 매번 전체 행을 읽지 않는다.
        if (!feedback.isAskAllowed(today)) return false
        val days = feedback.createdDays()
        if (today !in days || days.toSet().size < 2) return false
        feedback.markAsked(today)
        return true
    }
}
