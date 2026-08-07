package com.untangle.feature.chat.data.remote.dto

import com.untangle.core.database.model.TaskEntity
import com.untangle.feature.chat.domain.model.Importance
import com.untangle.feature.chat.domain.model.Task
import com.untangle.feature.chat.domain.model.DecomposeResult
import com.untangle.feature.chat.domain.model.DumpResult
import com.untangle.feature.chat.domain.model.SingleAddResult
import com.untangle.feature.chat.domain.model.SuggestResult

/** DIVERGENCE: missing/unknown → LOW. `TaskMapper.fromCode`의 null→MEDIUM과 다른 폴백이다. */
internal fun Int?.toImportanceOrLow(): Importance = when (this) {
    1 -> Importance.HIGH
    2 -> Importance.MEDIUM
    3 -> Importance.LOW
    else -> Importance.LOW
}

/** `ifBlank { null }` — 서버가 보낸 빈 문자열은 "값 없음"이지 빈 마감일이 아니다. */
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

internal fun DecomposeResponse.toDecomposeResult(): DecomposeResult = DecomposeResult(
    sessionId = sessionId.orEmpty(),
    items = items?.map { it.toTask() },
    options = options.orEmpty(),
    firstStep = firstStep?.toTask(),
    assistantText = assistantText.orEmpty(),
)

internal fun SuggestResponse.toSuggestResult(sessionId: String?): SuggestResult = SuggestResult(
    sessionId = sessionId,
    nowTaskTitle = nowTask?.title,
    nowTaskReason = nowTask?.reason.orEmpty(),
    nowTaskFirstStep = nowTask?.firstStep,
    assistantText = assistantText.orEmpty(),
)

/** `importance`는 정수 코드 그대로 — 서버는 도메인 enum이 아니라 wire 코드를 기대한다. */
internal fun TaskEntity.toTodayTaskDto(done: Boolean): TodayTaskDto = TodayTaskDto(
    clientTaskId = id,
    title = title,
    done = done,
    importance = importance,
    estimatedMinutes = estimatedMinutes,
    memo = memo,
)
