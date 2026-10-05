package com.untangle.feature.sync.data.remote.dto

import kotlinx.serialization.Serializable

/**
 * 응답 DTO 는 전 필드 nullable 이다 — 서버가 빠뜨린 필드에서 역직렬화가 터지는 대신 그 행 하나만
 * 적용하지 못하게 한다. 필수 여부 판정은 도메인으로 옮기는 ACL(`TaskSyncDtoMappers`)이 한다.
 */
@Serializable
internal data class TaskDto(
    val id: String? = null,
    val title: String? = null,
    val memo: String? = null,
    val importance: Int? = null,
    val estimatedMinutes: Int? = null,
    val plannedFor: String? = null,
    val plannedTime: String? = null,
    val status: String? = null,
    val parentId: String? = null,
    val sortOrder: Long? = null,
    val sourceSessionId: String? = null,
    val createdAt: String? = null,
    val updatedAt: String? = null,
    val deletedAt: String? = null,
    val remindAt: String? = null,
    /** 서버는 64비트, Room 은 32비트다 — 범위를 넘으면 잘라 저장하지 않고 그 행을 보류한다. */
    val focusedSeconds: Long? = null,
    val completedAt: String? = null,
    val measurementStatus: String? = null,
    val revision: Long? = null,
)

@Serializable
internal data class TaskIdDto(
    val id: String? = null,
    val deletedAt: String? = null,
    val revision: Long? = null,
)

@Serializable
internal data class TaskIdsResponse(
    val items: List<TaskIdDto>? = null,
    /** null = 마지막 페이지. 값이 있으면 URL 인코딩해 그대로 다음 요청에 싣는다. */
    val nextCursor: String? = null,
)

@Serializable
internal data class TaskBatchReadResponse(
    val items: List<TaskDto>? = null,
)

@Serializable
internal data class TaskCreatedResponse(
    val id: String? = null,
    val revision: Long? = null,
)

/** 삭제는 Task 전체를 돌려주지 않는다 — 확정된 삭제 시각과 revision 뿐이다. */
@Serializable
internal data class TaskDeletedResponse(
    val id: String? = null,
    val updatedAt: String? = null,
    val deletedAt: String? = null,
    val revision: Long? = null,
)

/** 409 본문에서 읽는 유일한 값. 다른 상태 코드에서는 본문을 열지 않는다. */
@Serializable
internal data class SyncErrorResponse(
    val code: String? = null,
)
