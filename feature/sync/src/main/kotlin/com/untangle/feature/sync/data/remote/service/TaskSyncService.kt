package com.untangle.feature.sync.data.remote.service

import com.untangle.feature.sync.data.remote.dto.TaskBatchReadRequest
import com.untangle.feature.sync.data.remote.dto.TaskBatchReadResponse
import com.untangle.feature.sync.data.remote.dto.TaskCreatedResponse
import com.untangle.feature.sync.data.remote.dto.TaskDeletedResponse
import com.untangle.feature.sync.data.remote.dto.TaskDto
import com.untangle.feature.sync.data.remote.dto.TaskIdsResponse
import com.untangle.feature.sync.data.remote.dto.TaskUpsertRequest
import com.untangle.feature.sync.data.remote.dto.FocusRecordCreatedResponse
import com.untangle.feature.sync.data.remote.dto.FocusRecordUploadRequest
import kotlinx.serialization.json.JsonObject
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.HTTP
import retrofit2.http.Header
import retrofit2.http.PATCH
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query

/**
 * 경로는 앞슬래시 없는 상대 경로 — baseUrl 이 이미 `.../api/v1/` 로 끝난다.
 *
 * `If-Match` 값은 호출자가 큰따옴표로 감싸 넘긴다([com.untangle.feature.sync.data.remote.datasource.asIfMatch]).
 * Retrofit 의 [Query] 는 값을 URL 인코딩하므로 커서를 받은 그대로 넘기면 된다.
 */
internal interface TaskSyncService {

    @POST("tasks")
    suspend fun createTask(@Body body: TaskUpsertRequest): Response<TaskCreatedResponse>

    @GET("tasks/ids")
    suspend fun getTaskIds(
        @Query("cursor") cursor: String?,
        @Query("limit") limit: Int,
    ): Response<TaskIdsResponse>

    @POST("tasks/batch-read")
    suspend fun batchRead(@Body body: TaskBatchReadRequest): Response<TaskBatchReadResponse>

    /** 본문은 `toPatchBody` 가 만든 JSON — 재조회 표식이 있는 행에서는 `plannedTime` 키가 없다. */
    @PATCH("tasks/{taskId}")
    suspend fun patchTask(
        @Path("taskId") taskId: String,
        @Header("If-Match") ifMatch: String,
        @Body body: JsonObject,
    ): Response<TaskDto>

    /**
     * `@DELETE` 는 본문 없는 삭제라 [DELETE] 로 충분하지만, 응답 본문을 받으므로 반환 타입만
     * 다르다 — 서버가 확정한 삭제 시각과 revision 을 그 응답에서 읽는다.
     */
    @HTTP(method = "DELETE", path = "tasks/{taskId}")
    suspend fun deleteTask(
        @Path("taskId") taskId: String,
        @Header("If-Match") ifMatch: String,
    ): Response<TaskDeletedResponse>

    /** 구간은 정정 대상이 아니라 수집 기록이라 `If-Match` 가 없다. */
    @POST("focus-records")
    suspend fun uploadFocusRecord(
        @Body body: FocusRecordUploadRequest,
    ): Response<FocusRecordCreatedResponse>
}
