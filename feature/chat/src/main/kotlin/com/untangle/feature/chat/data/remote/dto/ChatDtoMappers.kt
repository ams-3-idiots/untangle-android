package com.untangle.feature.chat.data.remote.dto

import com.untangle.core.common.model.Importance
import com.untangle.core.database.model.TaskEntity
import com.untangle.feature.chat.domain.model.Task
import com.untangle.feature.chat.domain.model.DecomposeResult
import com.untangle.feature.chat.domain.model.DumpResult
import com.untangle.feature.chat.domain.model.SingleAddResult
import com.untangle.feature.chat.domain.model.SuggestResult

/*
 * DTO→domain ACL — all-nullable DTO를 non-null 도메인 결과로 lift, 전송 타입이 `domain/`/
 * `presentation/`을 넘지 않게 가둔다. 역방향(Room [TaskEntity] → WhatNow 요청 payload)도
 * wire-DTO 매핑이라 여기 있다.
 */

/** Missing/unknown 코드 → LOW(AI 기본값 — TaskMapper의 null→MEDIUM과 다른 폴백, ChatDtoMappersTest가 고정). */
internal fun Int?.toImportanceOrLow(): Importance = when (this) {
    1 -> Importance.HIGH
    2 -> Importance.MEDIUM
    3 -> Importance.LOW
    else -> Importance.LOW
}

/**
 * [TaskDraftDto] → [Task] — **전 필드 lift**(여기서 필드를 떨구면 AI가 준 값이 저장 컬럼에 닿지
 * 못하고 사라진다). 문자열은 `ifBlank { null }` 방어: 서버의 빈 문자열은 "값 없음"이지 빈 마감일이 아니다.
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

/** [sessionId] is threaded in from the session the repository created. */
internal fun DumpResponse.toDumpResult(sessionId: String?): DumpResult = DumpResult(
    sessionId = sessionId,
    tasks = tasks.orEmpty().map { it.toTask() },
    assistantText = assistantText.orEmpty(),
)

internal fun SingleAddResponse.toSingleAddResult(sessionId: String?): SingleAddResult = SingleAddResult(
    sessionId = sessionId,
    task = task?.toTask(),
    assistantText = assistantText.orEmpty(),
)

/** **[items] preserves null**(question vs. decompose turn — [DecomposeResult]); [sessionId]는 body에서. */
internal fun DecomposeResponse.toDecomposeResult(): DecomposeResult = DecomposeResult(
    sessionId = sessionId.orEmpty(),
    items = items?.map { it.toTask() },
    options = options.orEmpty(),
    firstStep = firstStep?.toTask(),
    assistantText = assistantText.orEmpty(),
)

/** Flattens the nested `nowTask`; `reorderedTaskIds`는 미사용이라 드롭. */
internal fun SuggestResponse.toSuggestResult(sessionId: String?): SuggestResult = SuggestResult(
    sessionId = sessionId,
    nowTaskTitle = nowTask?.title,
    nowTaskReason = nowTask?.reason.orEmpty(),
    nowTaskFirstStep = nowTask?.firstStep,
    assistantText = assistantText.orEmpty(),
)

/** Raw 정수 `importance` 코드 그대로 통과 — 서버는 도메인 enum이 아니라 wire 코드를 기대한다. */
internal fun TaskEntity.toTodayTaskDto(done: Boolean): TodayTaskDto = TodayTaskDto(
    clientTaskId = id,
    title = title,
    done = done,
    importance = importance,
    estimatedMinutes = estimatedMinutes,
    memo = memo,
)
