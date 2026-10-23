package com.untangle.feature.chat.domain.repository

import com.untangle.feature.chat.domain.model.ChatOutcome
import com.untangle.feature.chat.domain.model.TangleApplyResult
import com.untangle.feature.chat.domain.model.TangleInput
import com.untangle.feature.chat.domain.model.TangleProgress
import com.untangle.feature.chat.domain.model.TangleProposal
import com.untangle.feature.chat.domain.model.TangleTarget
import com.untangle.feature.chat.domain.model.TangleTurn

/**
 * 새 탱글(`/api/v2/tangle/*`) — 채팅 한 턴, 진행 상황, 동기화. 탱글은 앱 항목의 사본을 동기화로만 받으므로
 * 채팅 전에 바뀐 항목을 먼저 올리고, 제안 수락·거절은 채팅이 아니라 동기화로만 보낸다.
 */
internal interface TangleRepository {

    /** 멘션 칩·쪼갤 대상의 종류. 지워졌거나 샘플이거나 하위 작업인 id는 빠진다 — 탱글이 모르는 항목은 요청 전체를 403으로 만든다. */
    suspend fun selectedTargets(ids: List<String>): List<TangleTarget>

    /** 보내기 전에 [sync]를 한 번 돌린다(실패해도 채팅은 보낸다). 재시도는 같은 [turnId]·같은 본문이다. */
    suspend fun chat(
        sessionId: String,
        turnId: String,
        input: TangleInput,
        targets: List<TangleTarget>,
    ): ChatOutcome<TangleTurn>

    /** 대기 표시용 — 실패는 null이고 호출자는 직전 문구를 유지한다. */
    suspend fun progress(sessionId: String, turnId: String): TangleProgress?

    /**
     * 연산을 한 트랜잭션으로 기기에 적용하고 결과를 보관한다. 하나라도 적용할 수 없으면 아무것도 바꾸지 않는다.
     * 보관한 결과는 [sync]가 보낸다(수락·거절은 화면을 막지 않도록 동기화를 기다리지 않는다).
     */
    suspend fun accept(sessionId: String?, proposal: TangleProposal): TangleApplyResult

    /** 거절을 보관만 한다 — 보내는 것은 [sync]다. */
    suspend fun reject(proposalId: String)

    /** 마지막 동기화 뒤 바뀐 상위 항목과 보관 중인 제안 결과를 올린다. 모두 서버가 확인했으면 true. */
    suspend fun sync(): Boolean
}
