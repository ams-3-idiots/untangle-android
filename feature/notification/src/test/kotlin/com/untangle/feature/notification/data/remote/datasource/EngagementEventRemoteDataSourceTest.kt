package com.untangle.feature.notification.data.remote.datasource

import com.google.common.truth.Truth.assertThat
import com.untangle.feature.notification.data.remote.dto.EngagementBatchRequestDto
import com.untangle.feature.notification.data.remote.dto.EngagementEventDto
import com.untangle.feature.notification.data.remote.service.EngagementEventService
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory

class EngagementEventRemoteDataSourceTest {

    private lateinit var server: MockWebServer
    private lateinit var dataSource: EngagementEventRemoteDataSource

    @Before
    fun setUp() {
        server = MockWebServer().apply { start() }
        val retrofit = Retrofit.Builder()
            .baseUrl(server.url("/api/v1/"))
            .addConverterFactory(Json { ignoreUnknownKeys = true }.asConverterFactory("application/json".toMediaType()))
            .build()
        dataSource = EngagementEventRemoteDataSource(retrofit.create(EngagementEventService::class.java))
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun `계정 헤더와 설치 id와 이벤트로 POST 하고 수락과 거절을 읽는다`() = runTest {
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"acceptedEventIds":["e1"],"rejected":[{"eventId":"e2","reason":"sequence_conflict"}],"extra":1}""",
            ),
        )

        val response = dataSource.postBatch("acct-1", request())

        val recorded = server.takeRequest()
        assertThat(recorded.method).isEqualTo("POST")
        assertThat(recorded.path).isEqualTo("/api/v1/engagement-events/batch")
        assertThat(recorded.getHeader("X-Expected-Account")).isEqualTo("acct-1")
        val body = Json.parseToJsonElement(recorded.body.readUtf8()).jsonObject
        assertThat(body.getValue("installationId").jsonPrimitive.content).isEqualTo("inst-1")
        val event = body.getValue("events").jsonArray.single().jsonObject
        assertThat(event.getValue("sequence").jsonPrimitive.long).isEqualTo(3)
        assertThat(event.getValue("type").jsonPrimitive.content).isEqualTo("engagement_state_observed")
        assertThat(event.getValue("properties").jsonObject.getValue("foreground").jsonPrimitive.boolean).isTrue()
        assertThat(response.acceptedEventIds).containsExactly("e1")
        assertThat(response.rejected.single().reason).isEqualTo("sequence_conflict")
    }

    @Test
    fun `429 는 Retry-After 초를 싣고 404 는 code 로 읽힌다`() {
        server.enqueue(MockResponse().setResponseCode(429).setHeader("Retry-After", "120"))
        server.enqueue(
            MockResponse().setResponseCode(404)
                .setBody("""{"type":"about:blank","status":404,"code":"installation_not_found"}"""),
        )

        val tooMany = assertThrows(TooManyRequestsException::class.java) {
            runBlocking { dataSource.postBatch("acct-1", request()) }
        }
        val notFound = assertThrows(com.untangle.core.network.error.HttpResponseException::class.java) {
            runBlocking { dataSource.postBatch("acct-1", request()) }
        }

        assertThat(tooMany.retryAfterSeconds).isEqualTo(120)
        assertThat(notFound.errorCode()).isEqualTo(PROBLEM_INSTALLATION_NOT_FOUND)
    }

    private fun request() = EngagementBatchRequestDto(
        installationId = "inst-1",
        events = listOf(
            EngagementEventDto(
                eventId = "e1",
                sequence = 3,
                type = "engagement_state_observed",
                occurredAt = "2026-11-01T01:05:00.000Z",
                properties = buildJsonObject { put("foreground", true) },
            ),
        ),
    )
}
