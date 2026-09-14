package com.untangle.feature.onboarding.domain.repository

import com.untangle.feature.onboarding.domain.model.ChatOutcome
import com.untangle.feature.onboarding.domain.model.SessionTurn
import com.untangle.feature.onboarding.domain.model.Task

internal interface OnboardingRepository {

    /** 세션이 없으면 열고, 세션 만료(404)면 새 세션으로 같은 턴을 **한 번만** 다시 보낸다 — 호출자의 재시도 예산과 별개다. */
    suspend fun send(text: String, sent: List<Task>): ChatOutcome<SessionTurn>

    /** 전송 **순간에** 뜬다 — 미리 떠 두면 대기 중 사용자가 바꾼 내용을 못 싣는다. */
    suspend fun sessionTasks(): List<Task>

    /**
     * type=tasks 턴의 스냅샷을 로컬에 반영한다(한 트랜잭션). 반환은 반영 후 새 스냅샷.
     * [sent]는 이 턴에 서버로 보낸 목록 — 대기 중 사용자가 손댄 것을 가려내는 기준선이다.
     */
    suspend fun applyTurn(sessionId: String, sent: List<Task>, received: List<Task>): List<Task>

    /**
     * 완주가 아니라 **진입 시점에** 부른다: 완료를 AI 호출 성공에 걸면 호출이 계속 실패할 때 dismiss
     * 불가 시트를 빠져나갈 방법이 없다.
     */
    suspend fun setOnboardingChatDone()
}
