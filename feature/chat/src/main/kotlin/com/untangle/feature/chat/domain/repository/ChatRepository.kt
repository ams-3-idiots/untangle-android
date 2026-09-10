package com.untangle.feature.chat.domain.repository

import com.untangle.feature.chat.domain.model.ChatOutcome
import com.untangle.feature.chat.domain.model.ChatRecord
import com.untangle.feature.chat.domain.model.ChatTurn
import com.untangle.feature.chat.domain.model.CommittedTask
import com.untangle.feature.chat.domain.model.DecomposeResult
import com.untangle.feature.chat.domain.model.DumpResult
import com.untangle.feature.chat.domain.model.HomeSnapshot
import com.untangle.feature.chat.domain.model.SavedTodo
import com.untangle.feature.chat.domain.model.SessionTask
import com.untangle.feature.chat.domain.model.SingleAddResult
import com.untangle.feature.chat.domain.model.SuggestResult
import kotlinx.coroutines.flow.Flow

internal interface ChatRepository {

    fun observeUserName(): Flow<String?>

    suspend fun getSplitTargetTitle(id: String): String?

    /** 오늘 홈의 **1회성 스냅샷**(관찰 아님 — 대화 도중 개수가 흔들려 화면이 재구성되면 안 된다). */
    suspend fun homeSnapshot(): HomeSnapshot

    suspend fun addSplitTarget(title: String): String

    suspend fun createSession(): ChatOutcome<String>

    /** 세션을 만들지 않고 목록도 만들지 않는다 — 발급은 [createSession], 목록은 호출자가 든다. */
    suspend fun chat(
        sessionId: String,
        message: String,
        tasks: List<SessionTask>,
    ): ChatOutcome<ChatTurn>

    /**
     * 오늘 배정된 활성 부모 할 일 전부 + 각 부모의 활성 하위 단계 전부. 전송 **순간에** 뜬다:
     * 미리 떠 두면 대기 중 사용자가 바꾼 내용을 못 싣는다.
     */
    suspend fun sessionTasks(): List<SessionTask>

    /**
     * type=tasks 턴의 스냅샷을 로컬에 반영한다(한 트랜잭션). 반환은 반영 후 새 스냅샷.
     *
     * [sent]는 이 턴에 서버로 보낸 목록 — 대기 중 사용자가 손댄 것을 가려내는 기준선이다.
     * 응답에 없는 항목은 손대지 않는다(서버는 빼는 방식으로 삭제를 표현하지 않는다).
     */
    suspend fun applyTurn(
        sessionId: String,
        sent: List<SessionTask>,
        received: List<SessionTask>,
    ): List<SessionTask>

    suspend fun dump(text: String): ChatOutcome<DumpResult>

    suspend fun singleAdd(text: String): ChatOutcome<SingleAddResult>

    /** 쪼개기 start — 이 호출이 AI 세션을 **생성**한다; 응답은 question turn(options) 또는 steps. */
    suspend fun startDecompose(title: String, instruction: String?): ChatOutcome<DecomposeResult>

    suspend fun continueDecompose(sessionId: String, message: String): ChatOutcome<DecomposeResult>

    suspend fun suggest(situation: String): ChatOutcome<SuggestResult>

    suspend fun commit(items: List<CommittedTask>, parentId: String?, rawInput: String?): List<SavedTodo>

    /**
     * 온보딩 챗 **진입을 1회 기록**. 완주가 아니라 진입 시점에 쓰는 이유: 완료를 AI 호출 성공에
     * 걸면 호출이 계속 실패할 때 dismiss 불가 시트를 빠져나갈 방법이 없다.
     */
    suspend fun setOnboardingChatDone()

    /** 보관된 지금 세션. 행이 없으면 null. */
    suspend fun loadConversation(): ChatRecord?

    /** 전체 교체 — 한 트랜잭션. `sessionId`가 null이면 부르지 않는다(호출자 책임). */
    suspend fun saveConversation(record: ChatRecord)

    /** 포인터만 비운다 — 옛 세션 행은 남는다. */
    suspend fun startNewConversation()

    /** 서버 세션이 사라졌을 때: 포인터에 만료만 표시한다. 기록은 남는다. */
    suspend fun expireSession()

    /** 이미 완료로 체크된 채 저장된 항목 — [applyTurn]이 쓰는 새 행은 전부 `active`다. */
    suspend fun markDone(ids: List<String>)

    /** [applyTurn]의 스냅샷 반영이 건드리지 않는 두 축 — 수정 시트가 고친 값이 여기로 착지한다. */
    suspend fun setEstimateAndReminder(id: String, estimatedMinutes: Int?, remindAt: String?)
}
