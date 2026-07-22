package com.untangle.feature.chat

import com.untangle.core.common.model.Importance
import com.untangle.core.database.model.TaskEntity
import com.untangle.core.network.error.HttpResponseException
import com.untangle.core.network.error.HttpResponseStatus
import com.untangle.feature.chat.domain.model.CommittedTask
import com.untangle.feature.chat.domain.model.HomeSnapshot
import com.untangle.feature.chat.domain.model.SavedTodo
import com.untangle.feature.chat.presentation.CardDraft
import com.untangle.feature.chat.presentation.SuggestionCard

/*
 * Shared fixture builders for the feature:chat unit tests. Every constructor here is pinned to the
 * REAL production definitions (read from source, never guessed) so a schema/param drift breaks
 * compilation instead of silently passing. Feature-local `internal` symbols are reachable because the
 * test source set lives in the same Gradle module.
 */

/**
 * A confirmation [SuggestionCard] with sensible defaults; override only what a test asserts on.
 *
 * [id] is opaque here — production ids are turn-scoped (`"bd0#3"`, `cardId()` #131 후속) but every
 * consumer (`cardDrafts`/`checkedCardIds`/`detailCardId`) treats it as a plain key, so pure-function
 * tests may pass any stable string. ViewModel tests must read the real id off the state instead.
 */
internal fun card(
    id: String,
    title: String = "제목-$id",
    memo: String? = null,
    importance: Importance = Importance.MEDIUM,
    estimateMinutes: Int? = null,
    order: Int? = null,
): SuggestionCard = SuggestionCard(
    id = id,
    title = title,
    memo = memo,
    importance = importance,
    estimateMinutes = estimateMinutes,
    order = order,
)

/** A per-card edit [CardDraft]. */
internal fun draft(
    title: String,
    memo: String = "",
    importance: Importance = Importance.MEDIUM,
    minutes: Int? = null,
): CardDraft = CardDraft(title = title, memo = memo, importance = importance, minutes = minutes)

/** A [SavedTodo] (#131 — a committed row echoed back with its generated id). */
internal fun savedTodo(
    id: String,
    title: String = "saved-$id",
    estimatedMinutes: Int? = null,
): SavedTodo = SavedTodo(id = id, title = title, estimatedMinutes = estimatedMinutes)

/**
 * A [HomeSnapshot] (#148 — 오늘 배정된 최상위 할 일의 한 컷). 진입 정책 분기는 오직 이 두 축
 * (미완료 목록 / 완료 개수)만 읽으므로 테스트도 그것만 조립한다.
 */
internal fun homeSnapshot(
    active: List<SavedTodo> = emptyList(),
    doneCount: Int = 0,
): HomeSnapshot = HomeSnapshot(activeTasks = active, doneCount = doneCount)

/**
 * A [CommittedTask] (담기 domain input).
 *
 * 서버 메타데이터 4종([dueDate]·[dueTime]·[reminderMinutesBefore]·[sourceExcerpt] — #157)은 기본 null:
 * AI가 채워 보냈을 때만 실리는 값이라 대부분의 테스트는 건드리지 않는다.
 */
internal fun committed(
    title: String,
    memo: String? = null,
    importance: Importance = Importance.MEDIUM,
    estimatedMinutes: Int? = null,
    dueDate: String? = null,
    dueTime: String? = null,
    reminderMinutesBefore: Int? = null,
    sourceExcerpt: String? = null,
): CommittedTask = CommittedTask(
    title = title,
    memo = memo,
    importance = importance,
    estimatedMinutes = estimatedMinutes,
    dueDate = dueDate,
    dueTime = dueTime,
    reminderMinutesBefore = reminderMinutesBefore,
    sourceExcerpt = sourceExcerpt,
)

/**
 * A live [TaskEntity] row (only the 5 non-default columns are required).
 *
 * [plannedFor] (`'YYYY-MM-DD'`, the logical day a task is assigned to — #141) defaults to `null`
 * (미배정): rows handed back by a *stubbed* DAO are already the answer to a day-scoped query, so the
 * column only matters for tests that assert on the day axis itself.
 */
internal fun taskEntity(
    id: String,
    title: String = "task-$id",
    memo: String? = null,
    importance: Int? = null,
    estimatedMinutes: Int? = null,
    plannedFor: String? = null,
    sortOrder: Long = 1024L,
    createdAt: String = "2026-07-13T00:00:00.000Z",
    updatedAt: String = "2026-07-13T00:00:00.000Z",
): TaskEntity = TaskEntity(
    id = id,
    title = title,
    memo = memo,
    importance = importance,
    estimatedMinutes = estimatedMinutes,
    plannedFor = plannedFor,
    sortOrder = sortOrder,
    createdAt = createdAt,
    updatedAt = updatedAt,
)

/** An [HttpResponseException] carrying [status] (rawCode defaults to the status code). */
internal fun httpError(
    status: HttpResponseStatus,
    rawCode: Int = status.code,
): HttpResponseException = HttpResponseException(
    status = status,
    rawCode = rawCode,
    errorRequestUrl = "https://api.example/api/v1/x",
    msg = "boom",
    cause = null,
)
