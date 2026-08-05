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

/**
 * [id]는 여기선 불투명한 값 — 실제 카드 id는 턴 스코프(`"bd0#3"`)지만 소비처가 전부 평범한 키로
 * 다루므로 순수 함수 테스트는 아무 문자열이나 써도 된다. **ViewModel 테스트는 state에서 실제 id를
 * 읽어야 한다.**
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

internal fun draft(
    title: String,
    memo: String = "",
    importance: Importance = Importance.MEDIUM,
    minutes: Int? = null,
): CardDraft = CardDraft(title = title, memo = memo, importance = importance, minutes = minutes)

internal fun savedTodo(
    id: String,
    title: String = "saved-$id",
    estimatedMinutes: Int? = null,
): SavedTodo = SavedTodo(id = id, title = title, estimatedMinutes = estimatedMinutes)

internal fun homeSnapshot(
    active: List<SavedTodo> = emptyList(),
    doneCount: Int = 0,
): HomeSnapshot = HomeSnapshot(activeTasks = active, doneCount = doneCount)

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
 * [plannedFor]가 기본 `null`(미배정)인 이유 — stub DAO가 돌려주는 행은 이미 날짜 질의의 답이라,
 * 이 컬럼은 **날짜 축 자체를 단언하는 테스트에서만** 의미가 있다(그런 테스트는 직접 채워야 한다).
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
