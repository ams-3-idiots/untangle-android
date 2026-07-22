package com.untangle.feature.chat.domain.repository

import com.untangle.feature.chat.domain.model.ChatOutcome
import com.untangle.feature.chat.domain.model.CommittedTask
import com.untangle.feature.chat.domain.model.DecomposeResult
import com.untangle.feature.chat.domain.model.DumpResult
import com.untangle.feature.chat.domain.model.HomeSnapshot
import com.untangle.feature.chat.domain.model.OnboardingProgress
import com.untangle.feature.chat.domain.model.SavedTodo
import com.untangle.feature.chat.domain.model.SingleAddResult
import com.untangle.feature.chat.domain.model.SuggestResult
import kotlinx.coroutines.flow.Flow

/**
 * The chat slice's data seam. Two responsibilities:
 *  - **담기 write** [#84]: persists committed cards as real `TaskEntity` rows (the mobile-agreed
 *    `tasks` schema, #95) that surface on the home screen — offline over the Room
 *    [com.untangle.core.database.dao.TaskDao].
 *  - **AI co-planning** [#120]: the four flows (dump / single-add / decompose / suggest) now call the
 *    real backend (`data/remote/` — feature-owned Retrofit service unwrapped via `checkResponse`),
 *    returning domain [ChatOutcome]s. The mock scripts they replaced are gone.
 *
 * Interface in `domain/repository/`, implementation in `data/repository/`. The implementation owns
 * both boundaries: the Entity↔domain ACL (+ UUID id / timestamp / `sort_order`, #95) for 담기, and the
 * DTO↔domain ACL + Idempotency-Key + single `runCatching` exception→[com.untangle.core.network.error.HttpResponseStatus]
 * translation for the AI calls — so no persistence or transport type leaks past `data/`. `internal`.
 */
internal interface ChatRepository {

    /**
     * 온보딩에서 저장된 사용자 이름 스트림 (#129 인사말 개인화) — 미설정/blank는 `null`.
     * feature:login이 쓰고 chat은 읽기만 한다(공유 prefs SSOT = core:datastore, 계약 §3-A).
     */
    fun observeUserName(): Flow<String?>

    /**
     * The target todo's title by [id] (the task's UUID string — §5 (b) context card); `null` when
     * the row doesn't exist.
     */
    suspend fun getSplitTargetTitle(id: String): String?

    /**
     * 오늘(논리적 하루, 04:00 경계) 홈의 한 컷 (#148) — 재방문 진입 정책이 읽는 **1회성 스냅샷**.
     * 홈 스트림 2종의 현재 값을 각각 한 번씩 떠서 [HomeSnapshot]으로 접는다(관찰이 아니다: 진입·
     * 저장/스킵 직후에 "지금 몇 개인가"만 물으면 되고, 대화 도중 개수가 흔들려 화면이 재구성되면
     * 안 된다).
     */
    suspend fun homeSnapshot(): HomeSnapshot

    /**
     * Write-first Split (§5 · #117): the user typed the task they want to split (chip entry), so
     * persist it as a **new active top-level todo** and return its generated UUID id. That id becomes
     * the Split target ([parentId] for the committed subtasks). This is the local todo the AI-produced
     * steps are filed under — the AI decomposition itself goes through [startDecompose].
     */
    suspend fun addSplitTarget(title: String): String

    /**
     * 생각쏟아내기 (BrainDump) — create an AI session and structure the user's free [text] into tasks.
     * The implementation supplies `existingTaskTitles` (active todo titles, for de-duplication) and
     * `clientNow` itself; the caller passes only the user's text.
     */
    suspend fun dump(text: String): ChatOutcome<DumpResult>

    /**
     * 빠른추가 (QuickAdd) — create an AI session and distil the user's one-line [text] into a single
     * task draft.
     */
    suspend fun singleAdd(text: String): ChatOutcome<SingleAddResult>

    /**
     * 쪼개기 (Split) start — begin a decompose session for [title] (the task to split) with an
     * optional [instruction] (e.g. a schedule/how-fine hint). This call **creates** the AI session
     * (its [DecomposeResult.sessionId]); the response is either a question turn (options) or the
     * decomposed steps.
     */
    suspend fun startDecompose(title: String, instruction: String?): ChatOutcome<DecomposeResult>

    /**
     * 쪼개기 continue — send the user's [message] (a picked option, a typed answer, or "더 잘게") to an
     * existing decompose [sessionId], returning the next question turn or the decomposed steps.
     */
    suspend fun continueDecompose(sessionId: String, message: String): ChatOutcome<DecomposeResult>

    /**
     * 지금뭐하지 (WhatNow) — create an AI session and recommend one "now" pick for the user's
     * [situation]. The implementation supplies the current `todayTasks` (from Room) itself.
     */
    suspend fun suggest(situation: String): ChatOutcome<SuggestResult>

    /**
     * Persist the checked confirmation cards as real todos. BrainDump / QuickAdd commit top-level
     * tasks ([parentId] == null); Split commits subtasks under [parentId]. List order = run order,
     * carried by gap-allocated `sort_order` slots (#95 — UUID ids have no meaningful order). Every
     * card is stored `status = ACTIVE` with `sourceExcerpt = [rawInput]` (the non-destructive
     * original, REQ-AI-0b); title/memo/importance/estimate come from the card's detail draft.
     *
     * Returns the saved rows as [SavedTodo]s **in insertion order** (#131) — each carries the
     * repository-generated UUID id, so the BD flow can offer the just-saved todos as split-pick
     * candidates and onboarding can persist their ids for resume.
     */
    suspend fun commit(items: List<CommittedTask>, parentId: String?, rawInput: String?): List<SavedTodo>

    /**
     * Resolve the onboarding chat stage (#131) from the shared user prefs
     * (`onboardingSavedTaskIds`, core:datastore §3-A) + Room: no saved ids →
     * [OnboardingProgress.NotStarted]; saved ids → each is re-hydrated via the single-row DAO read
     * (soft-deleted/missing rows dropped) into [OnboardingProgress.TasksSaved]. If **none** survive,
     * the stale ids are cleared and the stage collapses to [OnboardingProgress.NotStarted].
     */
    suspend fun onboardingProgress(): OnboardingProgress

    /**
     * Record the onboarding brain-dump save (#131): persist the saved task [ids] (selection order)
     * to the shared prefs so a re-entry resumes at the split question ([onboardingProgress]).
     */
    suspend fun markOnboardingTasksSaved(ids: List<String>)

    /**
     * Mark the onboarding chat completed (#131): sets the shared `onboardingChatDone` flag (the
     * login gate stops forcing the sheet) and clears the intermediate saved-ids marker.
     */
    suspend fun setOnboardingChatDone()
}
