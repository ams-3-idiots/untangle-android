package com.untangle.feature.chat.domain.model

/**
 * Domain results of the four AI co-planning flows [#120] — the shape `data/repository/` returns after
 * unwrapping + ACL-mapping each endpoint's response, and the shape [ChatViewModel] renders into the
 * transcript. No transport type (DTO / `HttpResponseException`) is present here: the `data/` layer has
 * already translated success into these values and failure into [ChatOutcome.Failure]. Each result
 * carries the server [sessionId] so a follow-up call (continue-decompose, or storing
 * `source_session_id` on 담기) can reference it, plus the human `assistantText` bubble copy the AI
 * returned. Feature-local, `internal`.
 */

/**
 * Result of 생각쏟아내기 (BrainDump — `POST ai-sessions/{id}/dump`). [tasks] may be empty (the server
 * found nothing to structure — still a success, the UI just shows [assistantText] with no cards).
 */
internal data class DumpResult(
    val sessionId: String?,
    val tasks: List<Task>,
    val assistantText: String,
)

/**
 * Result of 빠른추가 (QuickAdd — `POST ai-sessions/{id}/single-add`). [task] is null when the server
 * could not distil a single task (success with no card — [assistantText] only).
 */
internal data class SingleAddResult(
    val sessionId: String?,
    val task: Task?,
    val assistantText: String,
)

/**
 * Result of 쪼개기 (Split — `POST ai-sessions/decompose` to start, `POST ai-sessions/{id}/decompose`
 * to continue). Two shapes distinguished by [items]:
 *  - **question turn** ([items] == null): the AI asks a clarifying question ([assistantText]) with
 *    [options] as suggested reply chips (free text is always allowed too).
 *  - **decompose turn** ([items] != null): the AI returns the ordered replacement steps, with
 *    [firstStep] carried separately (the single "start here" step; the confirmation card prepends it
 *    to [items] so 담기 files it as the first subtask).
 * [sessionId] is always present (decompose owns the session it created).
 */
internal data class DecomposeResult(
    val sessionId: String,
    val items: List<Task>?,
    val options: List<String>,
    val firstStep: Task?,
    val assistantText: String,
)

/**
 * Result of 지금뭐하지 (WhatNow — `POST ai-sessions/{id}/suggest`). The one recommended "now" pick
 * ([nowTaskTitle] — null when the server declined to pick), its [nowTaskReason] and optional
 * [nowTaskFirstStep], plus the [assistantText] intro. The `reorderedTaskIds` the server returns for
 * local re-ordering are **out of scope** for this issue (nowTask display + 담기 only), so they are not
 * modeled here.
 */
internal data class SuggestResult(
    val sessionId: String?,
    val nowTaskTitle: String?,
    val nowTaskReason: String,
    val nowTaskFirstStep: String?,
    val assistantText: String,
)
