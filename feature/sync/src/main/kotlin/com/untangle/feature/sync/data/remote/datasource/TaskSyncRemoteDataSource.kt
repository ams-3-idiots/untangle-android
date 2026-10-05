package com.untangle.feature.sync.data.remote.datasource

import com.untangle.core.network.checkResponse
import com.untangle.feature.sync.data.remote.dto.FocusRecordCreatedResponse
import com.untangle.feature.sync.data.remote.dto.FocusRecordUploadRequest
import com.untangle.feature.sync.data.remote.dto.TaskBatchReadRequest
import com.untangle.feature.sync.data.remote.dto.TaskCreatedResponse
import com.untangle.feature.sync.data.remote.dto.TaskDeletedResponse
import com.untangle.feature.sync.data.remote.dto.TaskDto
import com.untangle.feature.sync.data.remote.dto.TaskIdsResponse
import com.untangle.feature.sync.data.remote.dto.TaskPatchRequest
import com.untangle.feature.sync.data.remote.dto.TaskUpsertRequest
import com.untangle.feature.sync.data.remote.service.TaskSyncService
import javax.inject.Inject

/**
 * `checkResponse` 로 언랩만 한다 — 실패는 여기서 삼키거나 번역하지 않고
 * [com.untangle.feature.sync.data.remote.toSyncFailure] 한 지점이 갈라 본다.
 */
internal class TaskSyncRemoteDataSource @Inject constructor(
    private val service: TaskSyncService,
) {

    suspend fun createTask(body: TaskUpsertRequest): TaskCreatedResponse =
        checkResponse(service.createTask(body))

    /** [cursor] 는 직전 응답의 `nextCursor` 를 그대로 넘긴다 — Retrofit 이 URL 인코딩한다. */
    suspend fun taskIds(cursor: String?, limit: Int = ID_PAGE_LIMIT): TaskIdsResponse =
        checkResponse(service.getTaskIds(cursor, limit))

    suspend fun batchRead(ids: List<String>): List<TaskDto> =
        checkResponse(service.batchRead(TaskBatchReadRequest(ids))).items.orEmpty()

    suspend fun patchTask(taskId: String, revision: Long, body: TaskPatchRequest): TaskDto =
        checkResponse(service.patchTask(taskId, revision.asIfMatch(), body))

    suspend fun deleteTask(taskId: String, revision: Long): TaskDeletedResponse =
        checkResponse(service.deleteTask(taskId, revision.asIfMatch()))

    suspend fun uploadFocusRecord(body: FocusRecordUploadRequest): FocusRecordCreatedResponse =
        checkResponse(service.uploadFocusRecord(body))

    internal companion object {
        /** 서버가 받는 ID 대조 한 페이지의 크기(1..200). */
        const val ID_PAGE_LIMIT = 100

        /** 서버가 받는 상세 일괄 조회 한 요청의 상한. 호출자가 이 크기로 잘라 넘긴다. */
        const val BATCH_READ_LIMIT = 100
    }
}

/** 서버는 저장한 revision 을 큰따옴표로 감싼 값으로 받는다. 값이 없는 행은 생성 경로로 간다. */
internal fun Long.asIfMatch(): String = "\"" + this + "\""
