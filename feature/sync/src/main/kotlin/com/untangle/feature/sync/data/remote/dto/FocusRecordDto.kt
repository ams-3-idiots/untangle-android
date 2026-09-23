package com.untangle.feature.sync.data.remote.dto

import com.untangle.core.database.model.FocusRecordEntity
import kotlinx.serialization.Serializable

/** 구간 원본을 그대로 올린다 — 아홉 필드 전부 필수다. */
@Serializable
internal data class FocusRecordUploadRequest(
    val id: String,
    val taskId: String,
    val rootTaskId: String,
    val startedAt: String,
    val endedAt: String,
    val seconds: Int,
    val mode: String,
    val sessionId: String,
    val createdAt: String,
)

@Serializable
internal data class FocusRecordCreatedResponse(
    val id: String? = null,
)

internal fun FocusRecordEntity.toUploadRequest() = FocusRecordUploadRequest(
    id = id,
    taskId = taskId,
    rootTaskId = rootTaskId,
    startedAt = startedAt,
    endedAt = endedAt,
    seconds = seconds,
    mode = mode,
    sessionId = sessionId,
    createdAt = createdAt,
)
