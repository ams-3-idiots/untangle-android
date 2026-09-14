package com.untangle.feature.onboarding

import com.untangle.core.database.model.TaskEntity
import com.untangle.core.network.error.HttpResponseException
import com.untangle.core.network.error.HttpResponseStatus

internal fun taskEntity(
    id: String,
    title: String = "task-$id",
    memo: String? = null,
    estimatedMinutes: Int? = null,
    status: String = "active",
    parentId: String? = null,
    sortOrder: Long = 1024L,
    remindAt: String? = null,
): TaskEntity = TaskEntity(
    id = id,
    title = title,
    memo = memo,
    estimatedMinutes = estimatedMinutes,
    status = status,
    parentId = parentId,
    sortOrder = sortOrder,
    remindAt = remindAt,
    createdAt = "2026-07-13T00:00:00.000Z",
    updatedAt = "2026-07-13T00:00:00.000Z",
)

/** [body]는 `checkResponse`가 싣는 그대로의 에러 본문 원문(`cause.message`). */
internal fun httpError(
    status: HttpResponseStatus,
    body: String? = null,
): HttpResponseException = HttpResponseException(
    status = status,
    rawCode = status.code,
    errorRequestUrl = "https://api.example/api/v1/x",
    msg = "boom",
    cause = body?.let(::Throwable),
)
