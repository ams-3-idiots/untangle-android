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

/**
 * The chat slice's data seam — **담기 write**(offline over Room) + **AI co-planning**(real backend,
 * [ChatOutcome] 반환). 구현이 양쪽 ACL·단일 예외 번역을 소유해 persistence/전송 타입이 `data/`를
 * 넘지 않는다(정본: feature/chat/CLAUDE.md).
 */
internal interface ChatRepository {

    /** 온보딩 이름 스트림 — 미설정/blank는 `null`; login이 쓰고 chat은 읽기만(공유 prefs SSOT). */
    fun observeUserName(): Flow<String?>

    /** The target todo's title by [id] (UUID string); `null` when the row doesn't exist. */
    suspend fun getSplitTargetTitle(id: String): String?

    /** 오늘 홈의 **1회성 스냅샷**(관찰 아님 — 대화 도중 개수가 흔들려 화면이 재구성되면 안 된다). */
    suspend fun homeSnapshot(): HomeSnapshot

    /**
     * Write-first Split: 제목을 새 활성 최상위 할일로 저장, 반환된 UUID가 Split 타깃(commit의
     * `parentId`). 오늘 정원([com.untangle.feature.chat.domain.model.DAILY_TASK_CAP])이 차 있으면
     * **저장하지 않고 `null`** — 새 최상위 할 일을 만드는 경로라 정원 밖으로 새면 안 된다.
     */
    suspend fun addSplitTarget(title: String): String?

    /** 생각쏟아내기 (BrainDump) — `existingTaskTitles`·`clientNow`는 구현이 채운다(호출자는 텍스트만). */
    suspend fun dump(text: String): ChatOutcome<DumpResult>

    /** 빠른추가 (QuickAdd) — 한 줄 [text]를 단일 task draft로. */
    suspend fun singleAdd(text: String): ChatOutcome<SingleAddResult>

    /** 쪼개기 start — 이 호출이 AI 세션을 **생성**한다; 응답은 question turn(options) 또는 steps. */
    suspend fun startDecompose(title: String, instruction: String?): ChatOutcome<DecomposeResult>

    /** 쪼개기 continue — 기존 [sessionId]에 [message]를 보내 다음 question turn 또는 steps를 받는다. */
    suspend fun continueDecompose(sessionId: String, message: String): ChatOutcome<DecomposeResult>

    /** 지금뭐하지 (WhatNow) — [situation]으로 "now" pick 하나를 추천받는다(`todayTasks`는 구현이 채운다). */
    suspend fun suggest(situation: String): ChatOutcome<SuggestResult>

    /**
     * 체크된 확정 카드를 실제 todo로 저장 — BrainDump/QuickAdd → top-level([parentId] == null),
     * Split → [parentId]의 하위. Returns [SavedTodo]s in insertion order(→ split-pick 후보).
     */
    suspend fun commit(items: List<CommittedTask>, parentId: String?, rawInput: String?): List<SavedTodo>

    /**
     * 온보딩 챗 **진입을 1회 기록**(공유 prefs `onboardingChatDone`). 완주가 아니라 진입 시점에 쓰는
     * 이유: 완료를 AI 호출 성공에 걸면 호출이 계속 실패할 때 dismiss 불가 시트를 빠져나갈 방법이
     * 없다. 강제는 최초 1회 세션으로 소진되고, 그 세션은 app의 시트 래치가 끝까지 끌고 간다.
     */
    suspend fun setOnboardingChatDone()
}
