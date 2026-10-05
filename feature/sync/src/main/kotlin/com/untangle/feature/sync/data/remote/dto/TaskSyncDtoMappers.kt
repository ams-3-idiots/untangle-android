package com.untangle.feature.sync.data.remote.dto

import com.untangle.core.database.model.TaskEntity
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject

/**
 * 서버 값을 기존 행에 반영할 때 **API 에 없는 로컬 컬럼을 null 로 덮지 않는다** — 다섯 컬럼
 * (`due_date`·`due_time`·`reminder_minutes_before`·`source_excerpt`·`edited_at`)은 이번 계약의
 * 범위 밖이라 서버가 값을 모른다. 서버에서 처음 내려받아 새 행을 만들 때는 로컬 기본값을 쓴다.
 * `planned_time` 은 반대로 서버 값을 따른다 — 기존 행에서 넘겨받으면 서버가 지운 시각이 기기에 남는다.
 *
 * null 을 돌려주면 그 행은 적용하지 않고 보류한다 — 필수 값이 비었거나 시각을 읽지 못했거나
 * 누적 초가 Room 의 32비트를 넘은 경우다.
 */
internal fun TaskDto.toEntityOrNull(existing: TaskEntity?): TaskEntity? {
    val rowId = id ?: return null
    val rowTitle = title ?: return null
    val rowStatus = status ?: return null
    val rowSortOrder = sortOrder ?: return null
    val rowCreatedAt = createdAt?.toRoomTimestampOrNull() ?: return null
    val rowUpdatedAt = updatedAt?.toRoomTimestampOrNull() ?: return null
    val rowFocusedSeconds = (focusedSeconds ?: 0L).toRoomFocusedSecondsOrNull() ?: return null
    val rowDeletedAt = deletedAt?.let { it.toRoomTimestampOrNull() ?: return null }
    val rowRemindAt = remindAt?.let { it.toRoomTimestampOrNull() ?: return null }
    val rowCompletedAt = completedAt?.let { it.toRoomTimestampOrNull() ?: return null }

    return TaskEntity(
        id = rowId,
        title = rowTitle,
        memo = memo,
        importance = importance,
        estimatedMinutes = estimatedMinutes,
        dueDate = existing?.dueDate,
        dueTime = existing?.dueTime,
        reminderMinutesBefore = existing?.reminderMinutesBefore,
        plannedFor = plannedFor,
        plannedTime = plannedTime,
        sourceExcerpt = existing?.sourceExcerpt,
        status = rowStatus,
        parentId = parentId,
        sortOrder = rowSortOrder,
        sourceSessionId = sourceSessionId,
        editedAt = existing?.editedAt,
        createdAt = rowCreatedAt,
        updatedAt = rowUpdatedAt,
        deletedAt = rowDeletedAt,
        remindAt = rowRemindAt,
        focusedSeconds = rowFocusedSeconds,
        completedAt = rowCompletedAt,
    )
}

/**
 * 시각은 Room 에 저장된 값을 그대로 보낸다 — 보내는 시점의 현재 시각으로 바꾸면 재시도마다 본문이
 * 달라져 서버가 같은 요청으로 알아보지 못한다. Room 포맷(`...Z`)은 offset 이 붙은 ISO-8601 이다.
 */
internal fun TaskEntity.toUpsertRequest(measurementStatus: String) = TaskUpsertRequest(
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
    sourceSessionId = sourceSessionId,
    createdAt = createdAt,
    updatedAt = updatedAt,
    deletedAt = deletedAt,
    remindAt = remindAt,
    focusedSeconds = focusedSeconds.toLong(),
    completedAt = completedAt,
    measurementStatus = measurementStatus,
)

/**
 * `id`·`importance`·`parent_id`·`source_session_id`·`created_at`·`deleted_at`·
 * `measurement_status` 는 싣지 않는다 — 서버가 PATCH 로 바꾸지 않는 필드다. 삭제는 DELETE 가,
 * 계측 집단은 최초 저장이 정한다.
 */
internal fun TaskEntity.toPatchRequest() = TaskPatchRequest(
    title = title,
    memo = memo,
    estimatedMinutes = estimatedMinutes,
    plannedFor = plannedFor,
    plannedTime = plannedTime,
    status = status,
    sortOrder = sortOrder,
    updatedAt = updatedAt,
    remindAt = remindAt,
    focusedSeconds = focusedSeconds.toLong(),
    completedAt = completedAt,
)

private const val PLANNED_TIME_KEY = "plannedTime"

/**
 * 재조회 표식이 있는 행은 `plannedTime` 키를 **뺀다** — 그 행의 기기 값 null 은 "아직 모름"이라 실으면
 * 서버가 다른 기기가 정한 시각을 지운다. 요청 DTO 에 기본값을 둘 수 없어 직렬화한 본문에서 뺀다.
 */
internal fun TaskEntity.toPatchBody(json: Json, withPlannedTime: Boolean): JsonObject {
    val body = json.encodeToJsonElement(TaskPatchRequest.serializer(), toPatchRequest()).jsonObject
    return if (withPlannedTime) body else JsonObject(body - PLANNED_TIME_KEY)
}
