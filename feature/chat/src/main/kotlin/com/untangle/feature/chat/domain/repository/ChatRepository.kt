package com.untangle.feature.chat.domain.repository

import com.untangle.feature.chat.domain.model.ChatOutcome
import com.untangle.feature.chat.domain.model.CommittedTask
import com.untangle.feature.chat.domain.model.DecomposeResult
import com.untangle.feature.chat.domain.model.DumpResult
import com.untangle.feature.chat.domain.model.HomeSnapshot
import com.untangle.feature.chat.domain.model.SavedTodo
import com.untangle.feature.chat.domain.model.SingleAddResult
import com.untangle.feature.chat.domain.model.SuggestResult
import kotlinx.coroutines.flow.Flow

internal interface ChatRepository {

    /** 미설정·blank는 `null`. login이 쓰고 chat은 읽기만 한다(공유 prefs SSOT). */
    fun observeUserName(): Flow<String?>

    /** `null` = 그 행이 없다. */
    suspend fun getSplitTargetTitle(id: String): String?

    /** 관찰이 아니라 1회성 — 대화 도중 개수가 흔들리면 화면이 재구성된다. */
    suspend fun homeSnapshot(): HomeSnapshot

    /**
     * 제목을 새 활성 최상위 할일로 저장하고 그 UUID(= commit의 `parentId`)를 반환한다.
     * 오늘 정원([DAILY_TASK_CAP])이 차 있으면 **저장하지 않고 `null`**.
     */
    suspend fun addSplitTarget(title: String): String?

    suspend fun dump(text: String): ChatOutcome<DumpResult>

    suspend fun singleAdd(text: String): ChatOutcome<SingleAddResult>

    suspend fun startDecompose(title: String, instruction: String?): ChatOutcome<DecomposeResult>

    suspend fun continueDecompose(sessionId: String, message: String): ChatOutcome<DecomposeResult>

    suspend fun suggest(situation: String): ChatOutcome<SuggestResult>

    /** 반환은 삽입 순서 — split-pick 후보가 이 순서를 그대로 쓴다. */
    suspend fun commit(items: List<CommittedTask>, parentId: String?, rawInput: String?): List<SavedTodo>

    /**
     * 완주가 아니라 **진입** 시점에 쓴다 — 완료를 AI 호출 성공에 걸면 호출이 계속 실패할 때
     * dismiss 불가 시트를 빠져나갈 방법이 없다.
     */
    suspend fun setOnboardingChatDone()
}
