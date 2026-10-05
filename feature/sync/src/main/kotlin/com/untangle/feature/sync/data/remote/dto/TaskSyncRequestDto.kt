package com.untangle.feature.sync.data.remote.dto

import kotlinx.serialization.Serializable

/**
 * 어느 필드에도 기본값을 두지 않는다 — kotlinx.serialization 은 기본값과 같은 값을 본문에서
 * 빼는데, PATCH 에서 "생략"과 "null 로 비운다"는 서로 다른 뜻이라 그 생략이 곧 계약 위반이 된다.
 */
@Serializable
internal data class TaskUpsertRequest(
    val id: String,
    val title: String,
    val memo: String?,
    val importance: Int?,
    val estimatedMinutes: Int?,
    val plannedFor: String?,
    val plannedTime: String?,
    val status: String,
    val parentId: String?,
    val sortOrder: Long,
    val sourceSessionId: String?,
    val createdAt: String,
    val updatedAt: String,
    val deletedAt: String?,
    val remindAt: String?,
    val focusedSeconds: Long,
    val completedAt: String?,
    val measurementStatus: String,
)

/**
 * 서버가 PATCH 로 받아 주는 가변 필드 전부를 싣는다. 바뀐 필드만 추리지 않는 것은 변경 표식이 행
 * 하나(`updated_at`)뿐이라 어느 필드가 바뀌었는지를 알 방법이 없기 때문이고, 안전한 근거는
 * `If-Match` 다 — 서버 revision 이 우리가 아는 값과 같으면 모든 필드의 서버 값도 우리가 읽은 값이다.
 */
@Serializable
internal data class TaskPatchRequest(
    val title: String,
    val memo: String?,
    val estimatedMinutes: Int?,
    val plannedFor: String?,
    val plannedTime: String?,
    val status: String,
    val sortOrder: Long,
    val updatedAt: String,
    val remindAt: String?,
    val focusedSeconds: Long,
    val completedAt: String?,
)

@Serializable
internal data class TaskBatchReadRequest(
    val ids: List<String>,
)
