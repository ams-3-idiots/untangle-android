package com.untangle.feature.chat

import com.untangle.core.database.model.TaskEntity
import com.untangle.core.network.error.HttpResponseException
import com.untangle.core.network.error.HttpResponseStatus
import com.untangle.feature.chat.domain.model.HomeSnapshot
import com.untangle.feature.chat.domain.model.SavedTodo

internal fun savedTodo(
    id: String,
    title: String = "saved-$id",
    estimatedMinutes: Int? = null,
): SavedTodo = SavedTodo(id = id, title = title, estimatedMinutes = estimatedMinutes)

internal fun homeSnapshot(
    active: List<SavedTodo> = emptyList(),
    doneCount: Int = 0,
): HomeSnapshot = HomeSnapshot(activeTasks = active, doneCount = doneCount)

internal fun taskEntity(
    id: String,
    title: String = "task-$id",
    memo: String? = null,
    importance: Int? = null,
    estimatedMinutes: Int? = null,
    plannedFor: String? = null,
    status: String = "active",
    parentId: String? = null,
    sortOrder: Long = 1024L,
    remindAt: String? = null,
    createdAt: String = "2026-07-13T00:00:00.000Z",
    updatedAt: String = "2026-07-13T00:00:00.000Z",
): TaskEntity = TaskEntity(
    id = id,
    title = title,
    memo = memo,
    importance = importance,
    estimatedMinutes = estimatedMinutes,
    plannedFor = plannedFor,
    status = status,
    parentId = parentId,
    sortOrder = sortOrder,
    remindAt = remindAt,
    createdAt = createdAt,
    updatedAt = updatedAt,
)

/** [body]는 `checkResponse`가 싣는 그대로의 에러 본문 원문(`cause.message`). */
internal fun httpError(
    status: HttpResponseStatus,
    rawCode: Int = status.code,
    body: String? = null,
): HttpResponseException = HttpResponseException(
    status = status,
    rawCode = rawCode,
    errorRequestUrl = "https://api.example/api/v1/x",
    msg = "boom",
    cause = body?.let(::Throwable),
)
