package com.untangle.feature.chat.domain.repository

import com.untangle.feature.chat.domain.model.ChatResponse
import com.untangle.feature.chat.domain.model.ProposalApplication
import com.untangle.feature.chat.domain.model.ProposalResult
import com.untangle.feature.chat.domain.model.QuestionAnswer
import com.untangle.feature.chat.domain.model.SessionHistoryWindow
import com.untangle.feature.chat.domain.model.StoredMessage
import com.untangle.feature.chat.domain.model.TaskProposal
import kotlinx.coroutines.flow.Flow

internal interface ChatRepository {

    suspend fun getSplitTargetTitle(id: String): String?

    suspend fun createSession(): String

    /** 세션을 만들지 않는다 — 발급은 [createSession]. 할 일 목록은 서버가 자기 DB에서 읽는다. */
    suspend fun sendMessage(sessionId: String, message: String): ChatResponse

    /** 질문 묶음 제출 — 평문 `message` 대신 [questionSetId]와 질문마다 답 하나를 보낸다. 나머지는 [sendMessage]과 같다. */
    suspend fun submitAnswers(
        sessionId: String,
        questionSetId: String,
        answers: List<QuestionAnswer>,
    ): ChatResponse

    /** 지워지지 않은 할 일의 id → 제목. 찾지 못한 id는 결과에 없고, 어떻게 보일지는 쓰는 쪽이 정한다. */
    fun observeTaskTitles(ids: List<String>): Flow<Map<String, String>>

    // 대상이 활성 행이 아니면 `target_not_found`, 그 밖의 실패는 `apply_failed`다. 완료된 하위 작업은 그대로 남는다.
    suspend fun applyProposal(sessionId: String, proposal: TaskProposal): ProposalApplication

    /** 다음 채팅 요청([sendMessage]·[submitAnswers])에 실린다. 그 요청이 성공해야 지워진다. */
    suspend fun recordProposalResult(sessionId: String, result: ProposalResult)

    /**
     * 추가 카드면 만든 항목을, 삭제 카드면 지운 항목을 하위 작업과 함께, 변경 카드면 바꾼 값을 되돌리고 결과를 거절로
     * 덮어쓴다. [deletedAt]은 반영이 돌려준 스탬프, [completedIds]는 수락이 완료로 돌린 하위 작업이다. 되돌리기가
     * 실패하면 결과는 그대로 두고 false다.
     */
    suspend fun undoProposal(
        sessionId: String,
        proposal: TaskProposal,
        deletedAt: String?,
        completedIds: List<String> = emptyList(),
    ): Boolean

    /** 포인터가 없으면 null. 포인터가 옮겨지면 새 대화의 창을 방출한다. */
    fun observeConversation(limit: Int): Flow<SessionHistoryWindow?>

    /**
     * 새 대화를 만들고 포인터를 옮긴다(서버 세션 null, turnSeq 0). 옛 대화 행은 지우지 않는다.
     * [seed]는 순서대로 들어간다.
     *
     * @return 새 conversationId
     */
    suspend fun startConversation(seed: List<StoredMessage>): String

    suspend fun appendMessage(conversationId: String, message: StoredMessage)

    /** 한 트랜잭션으로 잇는다 — 한 턴의 AI 행과 카드가 일부만 남지 않는다. */
    suspend fun appendMessages(conversationId: String, messages: List<StoredMessage>)

    // 그 대화에서 messageId가 같은 행 전부에 닿는다 — id가 빈 사용자 발화 행을 대상으로 삼지 않는다.
    suspend fun updateMessage(conversationId: String, messageId: String, payload: String): Boolean

    /**
     * 서버가 거절한 묶음 답을 되돌린다 — [closed](닫은 묶음 행)로 덮어쓰고, 내용이 [rejected]와 같은 행 중 가장 나중 것
     * 하나를 지운다. 한 트랜잭션이라 중간에 끊겨도 답 행만 남아 묶음을 다시 볼 수 없게 되지 않는다.
     */
    suspend fun closeBundle(conversationId: String, closed: StoredMessage?, rejected: StoredMessage)

    /** 포인터가 [conversationId]를 가리킬 때만 갱신한다([setTurnSeq]도 같다) — 늦게 온 답이 새 대화의 포인터를 건드리지 않게. */
    suspend fun setServerSession(conversationId: String, serverSessionId: String?)

    suspend fun setTurnSeq(conversationId: String, turnSeq: Int)

    /** 이미 완료로 체크된 채 저장된 항목 — [applyProposal]이 쓰는 새 행은 전부 `active`다. */
    suspend fun markDone(ids: List<String>): List<String>
}
