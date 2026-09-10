package com.untangle.feature.chat.domain.repository

import com.untangle.feature.chat.domain.model.ChatOutcome
import com.untangle.feature.chat.domain.model.ChatTurn
import com.untangle.feature.chat.domain.model.CommittedTask
import com.untangle.feature.chat.domain.model.DecomposeResult
import com.untangle.feature.chat.domain.model.DumpResult
import com.untangle.feature.chat.domain.model.HomeSnapshot
import com.untangle.feature.chat.domain.model.SavedTodo
import com.untangle.feature.chat.domain.model.SessionTaskInput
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
        tasks: List<SessionTaskInput>,
    ): ChatOutcome<ChatTurn>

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
}
