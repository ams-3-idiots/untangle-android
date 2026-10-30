package com.untangle.feature.chat.data.remote.service

import com.google.common.truth.Truth.assertThat
import com.untangle.feature.chat.data.di.chatHttpClient
import com.untangle.feature.chat.data.mapper.toRequestDto
import com.untangle.feature.chat.data.remote.dto.ChatRequestDto
import com.untangle.feature.chat.domain.model.ProposalResult
import com.untangle.feature.chat.domain.model.QuestionAnswer
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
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
    fun `chat opts into v3 and decodes planned schedule fields`() = runTest {
        server.enqueue(
            MockResponse().setBody(
                """
                {
                  "type": "proposal",
                  "message": "할 일을 정리했어요.",
                  "proposals": [{
                    "proposalId": "p-1",
                    "proposalType": "create_todo",
                    "changeType": "created",
                    "after": {
                      "title": "멘토링 준비하기",
                      "plannedFor": "2026-10-09",
                      "plannedTime": "09:00"
                    }
                  }]
                }
                """.trimIndent(),
            ),
        )

        val response = service.chat(
            sessionId = "session-1",
            key = "turn-key",
            timeZone = "Asia/Seoul",
            language = "en-US",
            taskFlush = "flushed",
            body = ChatRequestDto(message = "내일 오전 9시에 멘토링 준비하기"),
        )

        val request = requireNotNull(server.takeRequest(5, TimeUnit.SECONDS))
        // 쓰지 않는 묶음 필드는 null로도 나가지 않는다 — 두 형태를 섞으면 서버가 422로 거절한다.
        assertThat(request.body.readUtf8()).isEqualTo("""{"tasks":[],"message":"내일 오전 9시에 멘토링 준비하기"}""")
        assertThat(request.method).isEqualTo("POST")
        assertThat(request.path).isEqualTo("/api/v1/ai-sessions/session-1/chat")
        assertThat(request.headers.values("X-Ai-Chat-Version")).containsExactly("3")
        assertThat(request.getHeader("X-Time-Zone")).isEqualTo("Asia/Seoul")
        assertThat(request.getHeader("X-App-Language")).isEqualTo("en-US")
        assertThat(request.getHeader("X-Task-Flush")).isEqualTo("flushed")
        assertThat(request.getHeader("Idempotency-Key")).isEqualTo("turn-key")
        val task = requireNotNull(response.body()?.proposals?.single()?.after)
        assertThat(task.plannedFor).isEqualTo("2026-10-09")
        assertThat(task.plannedTime).isEqualTo("09:00")
    }

    @Test
    fun `bundle submission sends only the set id answers and tasks`() = runTest {
        server.enqueue(MockResponse().setBody("""{"type":"chat","message":"고마워요"}"""))
        val answers = listOf(
            QuestionAnswer.Choice(1, 2),
            QuestionAnswer.Text(2, "연구계획서 제출이 가장 급해요."),
            QuestionAnswer.Skip(3),
        ).map { it.toRequestDto() }

        service.chat("session-1", "submit-key", "Asia/Seoul", "ko", "none", ChatRequestDto(questionSetId = "set-1", answers = answers))

        val request = requireNotNull(server.takeRequest(5, TimeUnit.SECONDS))
        assertThat(request.body.readUtf8()).isEqualTo(
            """{"tasks":[],"questionSetId":"set-1","answers":[""" +
                """{"questionId":1,"type":"choice","optionId":2},""" +
                """{"questionId":2,"type":"text","text":"연구계획서 제출이 가장 급해요."},""" +
                """{"questionId":3,"type":"skip"}]}""",
        )
    }

    @Test
    fun `proposal results go out with only the keys of their case`() = runTest {
        server.enqueue(MockResponse().setBody("""{"type":"chat","message":"알겠어"}"""))
        val results = listOf(
            ProposalResult.Applied("p-1", "t-1"),
            ProposalResult.Failed("p-2", "target_not_found"),
            ProposalResult.Rejected("p-3"),
        ).map { it.toRequestDto() }

        service.chat("session-1", "turn-key", "Asia/Seoul", "ko", "none", ChatRequestDto(message = "다음", proposalResults = results))

        val request = requireNotNull(server.takeRequest(5, TimeUnit.SECONDS))
        assertThat(request.body.readUtf8()).isEqualTo(
            """{"tasks":[],"message":"다음","proposalResults":[""" +
                """{"proposalId":"p-1","decision":"accepted","applyStatus":"applied","appliedItemId":"t-1"},""" +
                """{"proposalId":"p-2","decision":"accepted","applyStatus":"failed","applyErrorCode":"target_not_found"},""" +
                """{"proposalId":"p-3","decision":"rejected"}]}""",
        )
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

    @Test
    fun `chat client waits longer than the shared one while keeping its interceptors`() {
        val shared = OkHttpClient.Builder().readTimeout(60, TimeUnit.SECONDS).callTimeout(60, TimeUnit.SECONDS)
            .addInterceptor { it.proceed(it.request()) }
            .build()

        val chat = chatHttpClient(shared)

        assertThat(chat.readTimeoutMillis).isEqualTo(110_000)
        assertThat(chat.callTimeoutMillis).isEqualTo(115_000)
        assertThat(chat.interceptors).isEqualTo(shared.interceptors)
    }
}
