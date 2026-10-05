package com.untangle.feature.sync.data.remote

import com.google.common.truth.Truth.assertThat
import com.untangle.core.database.model.TaskEntity
import com.untangle.core.network.error.HttpResponseException
import com.untangle.feature.sync.data.remote.datasource.TaskSyncRemoteDataSource
import com.untangle.feature.sync.data.remote.dto.TaskUpsertRequest
import com.untangle.feature.sync.data.remote.dto.toPatchBody
import com.untangle.feature.sync.data.remote.service.TaskSyncService
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory

class TaskSyncRemoteDataSourceTest {

    private lateinit var server: MockWebServer
    private lateinit var dataSource: TaskSyncRemoteDataSource
    private val json = Json { ignoreUnknownKeys = true }

    @Before
    fun setUp() {
        server = MockWebServer().apply { start() }
        val retrofit = Retrofit.Builder()
            // 앱과 같은 모양 — baseUrl 이 `/api/v1/` 로 끝나고 service 는 앞슬래시 없는 상대 경로다.
            .baseUrl(server.url("/api/v1/"))
            .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
            .build()
        dataSource = TaskSyncRemoteDataSource(retrofit.create(TaskSyncService::class.java))
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun createTask_postsEveryNullableFieldExplicitlySoOmissionNeverMeansKeep() = runTest {
        server.enqueue(jsonResponse(201, """{"id":"$ID","revision":1}"""))

        val created = dataSource.createTask(upsertRequest())

        val recorded = server.takeRequest()
        assertThat(recorded.method).isEqualTo("POST")
        assertThat(recorded.path).isEqualTo("/api/v1/tasks")
        val body = recorded.body.readUtf8()
        // 기본값을 두면 kotlinx.serialization 이 null 필드를 본문에서 빼는데, 그 생략은 PATCH 에서
        // "유지한다"는 뜻이라 계약이 갈린다. 생성에서도 같은 DTO 규율을 잠근다.
        assertThat(body).contains(""""memo":null""")
        assertThat(body).contains(""""completedAt":null""")
        assertThat(body).contains(""""measurementStatus":"OBSERVABLE"""")
        assertThat(body).contains(""""plannedTime":null""")
        assertThat(created.revision).isEqualTo(1L)
    }

    @Test
    fun taskIds_sendsTheCursorUrlEncodedAndStopsWhenNextCursorIsNull() = runTest {
        server.enqueue(
            jsonResponse(
                200,
                """{"items":[{"id":"$ID","deletedAt":null,"revision":3}],"nextCursor":null}""",
            ),
        )

        val page = dataSource.taskIds(cursor = "a b/c+d", limit = 200)

        val recorded = server.takeRequest()
        assertThat(recorded.method).isEqualTo("GET")
        // 받은 커서를 그대로 돌려보내되 URL 로는 인코딩되어야 한다 — 공백과 `/` 가 그대로 나가면
        // 다음 페이지 요청이 다른 위치를 가리킨다.
        assertThat(recorded.path).isEqualTo("/api/v1/tasks/ids?cursor=a%20b%2Fc%2Bd&limit=200")
        assertThat(page.nextCursor).isNull()
        assertThat(page.items?.single()?.revision).isEqualTo(3L)
    }

    @Test
    fun taskIds_omitsTheCursorOnTheFirstPage() = runTest {
        server.enqueue(jsonResponse(200, """{"items":[],"nextCursor":null}"""))

        dataSource.taskIds(cursor = null)

        assertThat(server.takeRequest().path).isEqualTo("/api/v1/tasks/ids?limit=100")
    }

    @Test
    fun batchRead_postsTheIdsAndReturnsItemsInWhateverOrderTheServerChose() = runTest {
        server.enqueue(
            jsonResponse(
                200,
                """{"items":[{"id":"second","revision":2},{"id":"$ID","revision":9}]}""",
            ),
        )

        val items = dataSource.batchRead(listOf(ID, "second"))

        val recorded = server.takeRequest()
        assertThat(recorded.path).isEqualTo("/api/v1/tasks/batch-read")
        assertThat(recorded.body.readUtf8()).isEqualTo("""{"ids":["$ID","second"]}""")
        // 순서에 기대지 않고 id 로 맞춘다는 계약이라 응답 순서를 단언하지 않는다.
        assertThat(items.map { it.id }).containsExactly(ID, "second")
    }

    @Test
    fun patchTask_wrapsTheStoredRevisionInDoubleQuotesForIfMatch() = runTest {
        server.enqueue(jsonResponse(200, """{"id":"$ID","title":"t","revision":2}"""))

        dataSource.patchTask(ID, revision = 1, body = patchBody())

        val recorded = server.takeRequest()
        assertThat(recorded.method).isEqualTo("PATCH")
        assertThat(recorded.path).isEqualTo("/api/v1/tasks/$ID")
        // 큰따옴표가 빠지면 서버가 ETag 로 읽지 못해 428 로 되돌아온다.
        assertThat(recorded.getHeader("If-Match")).isEqualTo(""""1"""")
    }

    @Test
    fun patchTask_omitsThePlannedTimeKeyButKeepsTheOtherNullsOnTheWire() = runTest {
        server.enqueue(jsonResponse(200, """{"id":"$ID","title":"t","plannedTime":"14:30","revision":2}"""))

        val response = dataSource.patchTask(ID, revision = 1, body = patchBody(withPlannedTime = false))

        val sent = Json.parseToJsonElement(server.takeRequest().body.readUtf8()).jsonObject
        assertThat(sent.containsKey("plannedTime")).isFalse()
        assertThat(sent["memo"]).isEqualTo(JsonNull)
        assertThat(sent["estimatedMinutes"]).isEqualTo(JsonNull)
        assertThat(sent["remindAt"]).isEqualTo(JsonNull)
        assertThat(sent["plannedFor"]).isEqualTo(JsonPrimitive("2026-09-22"))
        assertThat(response.plannedTime).isEqualTo("14:30")
    }

    @Test
    fun patchTask_sendsPlannedForAndPlannedTimeTogether() = runTest {
        server.enqueue(jsonResponse(200, """{"id":"$ID","title":"t","revision":2}"""))
        server.enqueue(jsonResponse(200, """{"id":"$ID","title":"t","revision":3}"""))

        dataSource.patchTask(ID, revision = 1, body = patchBody(plannedTime = "14:30"))
        dataSource.patchTask(ID, revision = 2, body = patchBody(plannedTime = null))

        val withTime = Json.parseToJsonElement(server.takeRequest().body.readUtf8()).jsonObject
        assertThat(withTime["plannedFor"]).isEqualTo(JsonPrimitive("2026-09-22"))
        assertThat(withTime["plannedTime"]).isEqualTo(JsonPrimitive("14:30"))
        val cleared = Json.parseToJsonElement(server.takeRequest().body.readUtf8()).jsonObject
        assertThat(cleared["plannedTime"]).isEqualTo(JsonNull)
    }

    @Test
    fun deleteTask_sendsIfMatchAndReadsTheServerConfirmedTombstone() = runTest {
        server.enqueue(
            jsonResponse(
                200,
                """{"id":"$ID","updatedAt":"$OFFSET_AT","deletedAt":"$OFFSET_AT","revision":3}""",
            ),
        )

        val deleted = dataSource.deleteTask(ID, revision = 2)

        val recorded = server.takeRequest()
        assertThat(recorded.method).isEqualTo("DELETE")
        assertThat(recorded.path).isEqualTo("/api/v1/tasks/$ID")
        assertThat(recorded.getHeader("If-Match")).isEqualTo(""""2"""")
        assertThat(deleted.revision).isEqualTo(3L)
    }

    @Test
    fun conflictBodies_splitIntoDistinctFailuresAndAnUnreadableOneIsHeld() = runTest {
        assertThat(failureFor(409, """{"code":"TASK_ALREADY_EXISTS"}"""))
            .isEqualTo(SyncFailure.AlreadyExists)
        assertThat(failureFor(409, """{"code":"PARENT_DELETED"}"""))
            .isEqualTo(SyncFailure.RemotelyDeleted)
        assertThat(failureFor(409, """{"code":"TASK_DELETED"}"""))
            .isEqualTo(SyncFailure.RemotelyDeleted)
        // 어느 갈래인지 모르는 채 지우거나 다시 만들지 않는다 — 보류로 접는다.
        assertThat(failureFor(409, "<html>gateway</html>"))
            .isEqualTo(SyncFailure.UnclassifiedConflict)
        assertThat(failureFor(409, """{"code":"SOMETHING_NEW"}"""))
            .isEqualTo(SyncFailure.UnclassifiedConflict)
    }

    @Test
    fun statusCodesOtherThan409AreClassifiedWithoutOpeningTheBody() = runTest {
        assertThat(failureFor(401, "not json")).isEqualTo(SyncFailure.Unauthorized)
        assertThat(failureFor(404, "not json")).isEqualTo(SyncFailure.NotFound)
        assertThat(failureFor(412, "not json")).isEqualTo(SyncFailure.RevisionConflict)
        assertThat(failureFor(422, "not json")).isEqualTo(SyncFailure.Unprocessable)
        assertThat(failureFor(428, "not json")).isEqualTo(SyncFailure.RevisionRequired)
        assertThat(failureFor(503, "not json")).isEqualTo(SyncFailure.Transient)
        assertThat(failureFor(418, "not json")).isEqualTo(SyncFailure.Unexpected)
    }

    private suspend fun failureFor(code: Int, body: String): SyncFailure {
        server.enqueue(jsonResponse(code, body))
        val thrown = assertThrows(HttpResponseException::class.java) {
            kotlinx.coroutines.runBlocking { dataSource.patchTask(ID, revision = 1, body = patchBody()) }
        }
        server.takeRequest()
        return thrown.toSyncFailure(json)
    }

    private fun jsonResponse(code: Int, body: String) = MockResponse()
        .setResponseCode(code)
        .setHeader("Content-Type", "application/json")
        .setBody(body)

    private fun upsertRequest() = TaskUpsertRequest(
        id = ID,
        title = "발표 자료 초안 만들기",
        memo = null,
        importance = 3,
        estimatedMinutes = null,
        plannedFor = "2026-09-22",
        plannedTime = null,
        status = "active",
        parentId = null,
        sortOrder = 1024,
        sourceSessionId = null,
        createdAt = ROOM_AT,
        updatedAt = ROOM_AT,
        deletedAt = null,
        remindAt = null,
        focusedSeconds = 0,
        completedAt = null,
        measurementStatus = "OBSERVABLE",
    )

    private fun patchBody(plannedTime: String? = "14:30", withPlannedTime: Boolean = true): JsonObject =
        TaskEntity(
            id = ID,
            title = "발표 자료 초안 만들기",
            plannedFor = "2026-09-22",
            plannedTime = plannedTime,
            status = "done",
            sortOrder = 1024,
            createdAt = ROOM_AT,
            updatedAt = ROOM_AT,
            focusedSeconds = 540,
            completedAt = ROOM_AT,
        ).toPatchBody(json, withPlannedTime)

    private companion object {
        const val ID = "f1506d62-f730-4c5c-8c11-e12ce895e471"
        const val ROOM_AT = "2026-09-22T01:00:00.000Z"
        const val OFFSET_AT = "2026-09-22T10:40:00+09:00"
    }
}
