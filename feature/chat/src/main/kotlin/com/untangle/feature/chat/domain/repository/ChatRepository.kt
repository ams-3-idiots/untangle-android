package com.untangle.feature.chat.domain.repository

import com.untangle.feature.chat.domain.model.ChatOutcome
import com.untangle.feature.chat.domain.model.ChatTurn
import com.untangle.feature.chat.domain.model.ConversationKind
import com.untangle.feature.chat.domain.model.ConversationWindow
import com.untangle.feature.chat.domain.model.HomeSnapshot
import com.untangle.feature.chat.domain.model.StoredMessage
import com.untangle.feature.chat.domain.model.Task
import kotlinx.coroutines.flow.Flow

internal interface ChatRepository {

    fun observeUserName(): Flow<String?>

    suspend fun getSplitTargetTitle(id: String): String?

    /** 오늘 홈의 **1회성 스냅샷**(관찰 아님 — 대화 도중 개수가 흔들려 화면이 재구성되면 안 된다). */
    suspend fun homeSnapshot(): HomeSnapshot

    suspend fun createSession(): ChatOutcome<String>

    /** 세션을 만들지 않고 목록도 만들지 않는다 — 발급은 [createSession], 목록은 호출자가 든다. */
    suspend fun chat(
        sessionId: String,
        message: String,
        tasks: List<Task>,
    ): ChatOutcome<ChatTurn>

    /**
     * 오늘 배정된 활성 부모 할 일 전부 + 각 부모의 활성 하위 단계 전부. 전송 **순간에** 뜬다:
     * 미리 떠 두면 대기 중 사용자가 바꾼 내용을 못 싣는다.
     */
    suspend fun sessionTasks(): List<Task>

    /**
     * type=tasks 턴의 스냅샷을 로컬에 반영한다(한 트랜잭션). 반환은 반영 후 새 스냅샷.
     *
     * [sent]는 이 턴에 서버로 보낸 목록 — 대기 중 사용자가 손댄 것을 가려내는 기준선이다.
     * 응답에 없는 항목은 손대지 않는다(서버는 빼는 방식으로 삭제를 표현하지 않는다).
     */
    suspend fun applyTurn(
        sessionId: String,
        sent: List<Task>,
        received: List<Task>,
    ): List<Task>

    /**
     * 온보딩 챗 **진입을 1회 기록**. 완주가 아니라 진입 시점에 쓰는 이유: 완료를 AI 호출 성공에
     * 걸면 호출이 계속 실패할 때 dismiss 불가 시트를 빠져나갈 방법이 없다.
     */
    suspend fun setOnboardingChatDone()

    /** 그 종류의 포인터가 없으면 null. 포인터가 옮겨지면 새 대화의 창을 방출한다. */
    fun observeConversation(kind: ConversationKind, limit: Int): Flow<ConversationWindow?>

    /**
     * 새 대화를 만들고 포인터를 옮긴다(서버 세션 null, turnSeq 0). 옛 대화 행은 지우지 않는다.
     * [seed]는 순서대로 들어간다.
     *
     * @return 새 conversationId
     */
    suspend fun startConversation(kind: ConversationKind, seed: List<StoredMessage>): String

    suspend fun appendMessage(conversationId: String, message: StoredMessage)

    // 아래 둘은 그 대화에서 messageId가 같은 행 전부에 닿는다 — id가 빈 사용자 발화 행을 대상으로 삼지 않는다.
    suspend fun updateMessage(conversationId: String, messageId: String, payload: String)

    /** 같은 자리(seq)에서 id와 내용을 함께 바꾼다 — 쪼개기 초안 교체용. */
    suspend fun replaceMessage(conversationId: String, oldMessageId: String, message: StoredMessage)


    /** 포인터가 [conversationId]를 가리킬 때만 갱신한다([setTurnSeq]도 같다) — 늦게 온 답이 새 대화의 포인터를 건드리지 않게. */
    suspend fun setServerSession(conversationId: String, serverSessionId: String?)

    suspend fun setTurnSeq(conversationId: String, turnSeq: Int)

    /** 이미 완료로 체크된 채 저장된 항목 — [applyTurn]이 쓰는 새 행은 전부 `active`다. */
    suspend fun markDone(ids: List<String>)

    /** [applyTurn]의 스냅샷 반영이 건드리지 않는 두 축 — 수정 시트가 고친 값이 여기로 착지한다. */
    suspend fun setEstimateAndReminder(id: String, estimatedMinutes: Int?, remindAt: String?)
}
