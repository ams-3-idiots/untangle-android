package com.untangle.feature.notification.data.remote.datasource

import com.google.common.truth.Truth.assertThat
import com.untangle.core.network.error.HttpResponseException
import com.untangle.feature.notification.data.remote.dto.InstallationRequestDto
import com.untangle.feature.notification.data.remote.service.NotificationInstallationService
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory

class NotificationInstallationRemoteDataSourceTest {

    private lateinit var server: MockWebServer
    private lateinit var dataSource: NotificationInstallationRemoteDataSource

    @Before
    fun setUp() {
        server = MockWebServer().apply { start() }
        val retrofit = Retrofit.Builder()
            .baseUrl(server.url("/api/v1/"))
            .addConverterFactory(Json.asConverterFactory("application/json".toMediaType()))
            .build()
        dataSource = NotificationInstallationRemoteDataSource(retrofit.create(NotificationInstallationService::class.java))
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun `설치 id 경로와 계정 헤더와 본문으로 PUT 하고 200 응답을 돌려준다`() = runTest {
        server.enqueue(
            MockResponse().setResponseCode(200)
                .setBody("""{"installationId":"inst-1","serverUpdatedAt":"2026-10-29T01:00:00Z"}"""),
        )

        val response = dataSource.putInstallation("inst-1", "acct-1", request(token = "fcm-token"))

        val recorded = server.takeRequest()
        assertThat(recorded.method).isEqualTo("PUT")
        assertThat(recorded.path).isEqualTo("/api/v1/notification-installations/inst-1")
        assertThat(recorded.getHeader("X-Expected-Account")).isEqualTo("acct-1")
        val body = Json.parseToJsonElement(recorded.body.readUtf8()).jsonObject
        assertThat(body.getValue("platform").jsonPrimitive.content).isEqualTo("android")
        assertThat(body.getValue("environment").jsonPrimitive.content).isEqualTo("dev")
        assertThat(body.getValue("timeZone").jsonPrimitive.content).isEqualTo("Asia/Seoul")
        assertThat(body.getValue("fcmToken").jsonPrimitive.content).isEqualTo("fcm-token")
        assertThat(body.getValue("capabilities").jsonArray).isEmpty()
        assertThat(body.keys).containsNoneOf("appVersion", "eventSchemaVersion", "pushAddress")
        assertThat(response.installationId).isEqualTo("inst-1")
    }

    @Test
    fun `토큰이 없으면 fcmToken 을 null 로 보낸다`() = runTest {
        server.enqueue(MockResponse().setResponseCode(200).setBody("{}"))

        dataSource.putInstallation("inst-1", "acct-1", request(token = null))

        val body = Json.parseToJsonElement(server.takeRequest().body.readUtf8()).jsonObject
        assertThat(body.getValue("fcmToken")).isEqualTo(JsonNull)
    }

    @Test
    fun `409 의 code 는 errorCode 로 읽히고 다른 실패는 null 이다`() {
        server.enqueue(problem(409, "stale_installation_observation"))
        server.enqueue(MockResponse().setResponseCode(500))

        val codes = List(2) {
            assertThrows(HttpResponseException::class.java) {
                runBlocking { dataSource.putInstallation("inst-1", "acct-2", request(token = "t")) }
            }.errorCode()
        }

        assertThat(codes).containsExactly(PROBLEM_STALE_OBSERVATION, null).inOrder()
    }

    @Test
    fun `설치 id 경로와 계정 헤더로 DELETE 하고 204 를 성공으로 받는다`() = runTest {
        server.enqueue(MockResponse().setResponseCode(204))

        dataSource.deleteInstallation("inst-1", "acct-1")

        val recorded = server.takeRequest()
        assertThat(recorded.method).isEqualTo("DELETE")
        assertThat(recorded.path).isEqualTo("/api/v1/notification-installations/inst-1")
        assertThat(recorded.getHeader("X-Expected-Account")).isEqualTo("acct-1")
    }

    @Test
    fun `DELETE 가 problem+json 으로 실패하면 HttpResponseException 을 던진다`() {
        server.enqueue(problem(404, "installation_not_found"))

        val thrown = assertThrows(HttpResponseException::class.java) {
            runBlocking { dataSource.deleteInstallation("inst-1", "acct-1") }
        }

        assertThat(thrown.rawCode).isEqualTo(404)
    }

    private fun problem(status: Int, code: String) = MockResponse().setResponseCode(status)
        .setHeader("Content-Type", "application/problem+json")
        .setBody("""{"type":"about:blank","title":"Conflict","status":$status,"code":"$code"}""")

    private fun request(token: String?) = InstallationRequestDto(
        platform = "android",
        environment = "dev",
        buildNumber = "18",
        timeZone = "Asia/Seoul",
        locale = "ko-KR",
        fcmToken = token,
        permission = "authorized",
        channelEnabled = true,
        observedAt = "2026-10-29T00:59:00Z",
        capabilities = emptyList(),
    )
}
