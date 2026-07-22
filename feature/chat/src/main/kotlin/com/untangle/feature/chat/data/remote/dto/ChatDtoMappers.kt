package com.untangle.feature.chat.data.remote.dto

import com.untangle.core.common.model.Importance
import com.untangle.core.database.model.TaskEntity
import com.untangle.feature.chat.domain.model.Task
import com.untangle.feature.chat.domain.model.DecomposeResult
import com.untangle.feature.chat.domain.model.DumpResult
import com.untangle.feature.chat.domain.model.SingleAddResult
import com.untangle.feature.chat.domain.model.SuggestResult

/*
 * ACL (anti-corruption layer) for the AI co-planning endpoints [#120]: the DTO→domain mapping that
 * lifts the defensive, all-nullable server DTOs (`ChatResponseDto.kt`) into the non-null feature domain
 * results (`ChatResult.kt`). Confined to `data/remote/dto` so no transport type crosses into
 * `domain/`/`presentation/` — the raw DTO stops here. The reverse direction (a Room [TaskEntity] →
 * the `todayTasks` request payload for WhatNow) also lives here since it is a wire-DTO mapping.
 */

/**
 * The server's integer importance code → the shared [Importance]. `1→HIGH, 2→MEDIUM, 3→LOW`, and any
 * missing/unknown code falls back to [Importance.LOW] — the AI default (#108). Explicit `when` so a
 * new [Importance] entry breaks the build instead of silently mis-mapping.
 */
internal fun Int?.toImportanceOrLow(): Importance = when (this) {
    1 -> Importance.HIGH
    2 -> Importance.MEDIUM
    3 -> Importance.LOW
    else -> Importance.LOW
}

/**
 * One server [TaskDraftDto] → the domain [Task] (title required, blank memo → null).
 *
 * **전 필드 lift** (#157): 예전에는 title/memo/importance/estimate 4개만 올리고 마감·알림·원문 발췌를
 * 여기서 버렸다 — 저장 컬럼은 #95에 이미 있는데도 AI가 준 값이 DB에 닿지 못했다. 문자열 필드는 memo와
 * 같은 방어 관례(`ifBlank { null }`)를 따른다: 서버가 빈 문자열을 보내면 "값 없음"이지 빈 마감일이 아니다.
 */
internal fun TaskDraftDto.toTask(): Task = Task(
    title = title.orEmpty(),
    memo = memo?.ifBlank { null },
    importance = importance.toImportanceOrLow(),
    estimatedMinutes = estimatedMinutes,
    dueDate = dueDate?.ifBlank { null },
    dueTime = dueTime?.ifBlank { null },
    reminderMinutesBefore = reminderMinutesBefore,
    sourceExcerpt = sourceExcerpt?.ifBlank { null },
)

/** BrainDump response → domain. [sessionId] is threaded in from the session the repository created. */
internal fun DumpResponse.toDumpResult(sessionId: String?): DumpResult = DumpResult(
    sessionId = sessionId,
    tasks = tasks.orEmpty().map { it.toTask() },
    assistantText = assistantText.orEmpty(),
)

/** QuickAdd response → domain. */
internal fun SingleAddResponse.toSingleAddResult(sessionId: String?): SingleAddResult = SingleAddResult(
    sessionId = sessionId,
    task = task?.toTask(),
    assistantText = assistantText.orEmpty(),
)

/**
 * Split response → domain. **[items] preserves null** (question turn vs. decompose turn — see
 * [DecomposeResult]); decompose owns the session it created so [sessionId] is taken from the body.
 */
internal fun DecomposeResponse.toDecomposeResult(): DecomposeResult = DecomposeResult(
    sessionId = sessionId.orEmpty(),
    items = items?.map { it.toTask() },
    options = options.orEmpty(),
    firstStep = firstStep?.toTask(),
    assistantText = assistantText.orEmpty(),
)

/** WhatNow response → domain (flattens the nested `nowTask`; `reorderedTaskIds` is out of scope, dropped). */
internal fun SuggestResponse.toSuggestResult(sessionId: String?): SuggestResult = SuggestResult(
    sessionId = sessionId,
    nowTaskTitle = nowTask?.title,
    nowTaskReason = nowTask?.reason.orEmpty(),
    nowTaskFirstStep = nowTask?.firstStep,
    assistantText = assistantText.orEmpty(),
)

/**
 * Room [TaskEntity] → the WhatNow [TodayTaskDto] request payload. The raw integer `importance` code
 * passes straight through (the server expects the wire code, not the domain enum). [done] is supplied
 * by the caller (active vs. completed query). Confined to `data/` — `TaskEntity` never leaks past it.
 */
internal fun TaskEntity.toTodayTaskDto(done: Boolean): TodayTaskDto = TodayTaskDto(
    clientTaskId = id,
    title = title,
    done = done,
    importance = importance,
    estimatedMinutes = estimatedMinutes,
    memo = memo,
)
