package com.untangle.feature.chat.domain.repository

import com.untangle.feature.chat.domain.model.ChatOutcome
import com.untangle.feature.chat.domain.model.CreatedTask
import com.untangle.feature.chat.domain.model.ChatTurn
import com.untangle.feature.chat.domain.model.ProposalApplication
import com.untangle.feature.chat.domain.model.ProposalResult
import com.untangle.feature.chat.domain.model.QuestionAnswer
import com.untangle.feature.chat.domain.model.SessionHistoryWindow
import com.untangle.feature.chat.domain.model.StoredMessage
import com.untangle.feature.chat.domain.model.Task
import com.untangle.feature.chat.domain.model.TaskPlacement
import com.untangle.feature.chat.domain.model.TaskProposal
import kotlinx.coroutines.flow.Flow

internal interface ChatRepository {

    suspend fun getSplitTargetTitle(id: String): String?

    suspend fun createSession(): ChatOutcome<String>

    /** 세션을 만들지 않고 목록도 만들지 않는다 — 발급은 [createSession], 목록은 호출자가 든다. */
    suspend fun chat(
        sessionId: String,
        message: String,
        tasks: List<Task>,
    ): ChatOutcome<ChatTurn>

    /** 질문 묶음 제출 — 평문 `message` 대신 [questionSetId]와 질문마다 답 하나를 보낸다. 나머지는 [chat]과 같다. */
    suspend fun submitAnswers(
        sessionId: String,
        questionSetId: String,
        answers: List<QuestionAnswer>,
        tasks: List<Task>,
    ): ChatOutcome<ChatTurn>

    /**
     * 요청에 싣는 목록: 오늘 일정 뒤에 투두리스트 항목(날짜 없는 행, `plannedFor` null)과 오늘 앞뒤 일정(다른 날 배정)을
     * 이어 붙이고(상한은 `ChatRepositoryImpl` 상수),
     * 각 부모의 활성 하위 단계를 싣는다. 전송 **순간에** 뜬다: 미리 떠 두면 대기 중 사용자가 바꾼 내용을 못 싣는다.
     * [targetId]와 [referencedIds](메시지 토큰이 가리키는 할 일, 상태·날짜 무관)가 빠졌으면 끝에 더하고, 합계가 서버 상한을
     * 넘으면 그 밖의 항목을 뒤에서 덜어 낸다.
     */
    suspend fun sessionTasks(targetId: String? = null, referencedIds: List<String> = emptyList()): List<Task>

    /** 지워지지 않은 할 일의 id → 제목. 찾지 못한 id는 결과에 없고, 어떻게 보일지는 쓰는 쪽이 정한다. */
    fun observeTaskTitles(ids: List<String>): Flow<Map<String, String>>

    /**
     * 쪼개기 후보: 오늘 배정된 활성 부모 할 일 뒤에 투두리스트 항목(각각 할 일 탭 순서) + 각 부모의 활성 하위 단계.
     * 다른 날 일정은 싣지 않는다.
     */
    suspend fun splitTargetTasks(): List<Task>

    /**
     * type=tasks 턴의 스냅샷을 로컬에 반영한다(한 트랜잭션). 반환은 이 트랜잭션에서 실제로 삽입한 행뿐이다.
     *
     * [sent]는 이 턴에 서버로 보낸 목록 — 대기 중 사용자가 손댄 것을 가려내는 기준선이다.
     * 아무것도 지우지 않는다 — 응답에 없는 항목은 손대지 않는다.
     */
    suspend fun applyTurn(
        sessionId: String,
        sent: List<Task>,
        received: List<Task>,
    ): List<CreatedTask>

    /**
     * 쪼개기 카드 저장 — [applyTurn]과 같은 반영에 더해 [baseline]의 하위 작업 중 [card]에 없는 것을 지운다.
     * 삭제는 카드 저장에만 둔다: 자동 반영까지 지우면 subtasks를 빠뜨린 응답이 하위 작업을 날린다.
     */
    suspend fun applySplit(sessionId: String, baseline: Task?, card: Task): List<CreatedTask>

    /** 쏟아내기 카드 저장 — 고른 [items]를 [applySplit]과 같은 카드 저장 규칙으로 반영하고 아무것도 지우지 않는다. */
    suspend fun applyDump(sessionId: String, items: List<Task>): List<CreatedTask>

    /** 지워졌거나 active가 아니면 null — 반영이 건너뛴 부모(대기 중 완료·보관)는 놓인 자리가 없다. */
    suspend fun getPlacement(id: String): TaskPlacement?

    // 대상이 활성 행이 아니면 `target_not_found`, 그 밖의 실패는 `apply_failed`다. 완료된 하위 작업은 그대로 남는다.
    suspend fun applyProposal(sessionId: String, proposal: TaskProposal): ProposalApplication

    /** 다음 채팅 요청([chat]·[submitAnswers])에 실린다. 그 요청이 성공해야 지워진다. */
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

    /** 이미 완료로 체크된 채 저장된 항목 — [applyTurn]·[applySplit]이 쓰는 새 행은 전부 `active`다. */
    suspend fun markDone(ids: List<String>): List<String>
}
