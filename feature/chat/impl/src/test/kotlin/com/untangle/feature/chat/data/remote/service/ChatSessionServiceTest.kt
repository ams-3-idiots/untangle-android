package com.untangle.feature.chat.data.remote.service

import com.google.common.truth.Truth.assertThat
import com.untangle.feature.chat.data.remote.dto.ChatTurnRequest
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Before
import org.junit.Test
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import java.util.concurrent.TimeUnit

class ChatSessionServiceTest {

    private lateinit var server: MockWebServer
    private lateinit var service: ChatSessionService

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        service = Retrofit.Builder()
            .baseUrl(server.url("/api/v1/"))
            .addConverterFactory(Json.asConverterFactory("application/json".toMediaType()))
            .build()
            .create(ChatSessionService::class.java)
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun `chat opts into v2 and decodes planned schedule fields`() = runTest {
        server.enqueue(
            MockResponse().setBody(
                """
                {
                  "type": "tasks",
                  "outcome": "dumped",
                  "message": "할 일을 정리했어요.",
                  "tasks": [{
                    "id": "task-1",
                    "title": "멘토링 준비하기",
                    "changeType": "created",
                    "plannedFor": "2026-10-09",
                    "plannedTime": "09:00"
                  }]
                }
                """.trimIndent(),
            ),
        )

        val response = service.chat(
            sessionId = "session-1",
            key = "turn-key",
            body = ChatTurnRequest(
                message = "내일 오전 9시에 멘토링 준비하기",
                tasks = emptyList(),
                capabilities = listOf("question_bundle"),
            ),
        )

        val request = requireNotNull(server.takeRequest(5, TimeUnit.SECONDS))
        assertThat(request.body.readUtf8()).contains("\"capabilities\":[\"question_bundle\"]")
        assertThat(request.method).isEqualTo("POST")
        assertThat(request.path).isEqualTo("/api/v1/ai-sessions/session-1/chat")
        assertThat(request.headers.values("X-Ai-Chat-Version")).containsExactly("2")
        assertThat(request.getHeader("Idempotency-Key")).isEqualTo("turn-key")
        val task = requireNotNull(response.body()?.tasks).single()
        assertThat(task.plannedFor).isEqualTo("2026-10-09")
        assertThat(task.plannedTime).isEqualTo("09:00")
    }

    @Test
    fun `session creation does not opt into a chat version`() = runTest {
        server.enqueue(MockResponse().setResponseCode(201).setBody("""{"sessionId":"session-1"}"""))

        val response = service.createSession(key = "session-key")

        val request = requireNotNull(server.takeRequest(5, TimeUnit.SECONDS))
        assertThat(request.path).isEqualTo("/api/v1/ai-sessions")
        assertThat(request.getHeader("X-Ai-Chat-Version")).isNull()
        assertThat(request.getHeader("Idempotency-Key")).isEqualTo("session-key")
        assertThat(response.body()?.sessionId).isEqualTo("session-1")
    }
}
