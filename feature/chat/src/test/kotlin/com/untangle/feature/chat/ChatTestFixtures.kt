package com.untangle.feature.chat

import com.untangle.core.database.model.TaskEntity
import com.untangle.core.network.error.HttpResponseException
import com.untangle.core.network.error.HttpResponseStatus

internal fun taskEntity(
    id: String,
    title: String = "task-$id",
    memo: String? = null,
    importance: Int? = null,
    estimatedMinutes: Int? = null,
    plannedFor: String? = null,
    plannedTime: String? = null,
    status: String = "active",
    parentId: String? = null,
    sortOrder: Long = 1024L,
    remindAt: String? = null,
    isSample: Boolean = false,
    createdAt: String = "2026-07-13T00:00:00.000Z",
    updatedAt: String = "2026-07-13T00:00:00.000Z",
): TaskEntity = TaskEntity(
    id = id,
    title = title,
    memo = memo,
    importance = importance,
    estimatedMinutes = estimatedMinutes,
    plannedFor = plannedFor,
    plannedTime = plannedTime,
    status = status,
    parentId = parentId,
    sortOrder = sortOrder,
    remindAt = remindAt,
    isSample = isSample,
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
