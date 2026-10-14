package com.untangle.feature.notice.data.remote.datasource

import com.google.common.truth.Truth.assertThat
import com.untangle.core.network.error.HttpResponseException
import com.untangle.core.network.error.HttpResponseStatus
import com.untangle.feature.notice.data.remote.dto.NoticeDto
import com.untangle.feature.notice.data.remote.dto.NoticeResponseDto
import com.untangle.feature.notice.data.remote.service.NoticeService
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import java.io.IOException
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test
import retrofit2.Response
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory

class NoticeRemoteDataSourceTest {

    private lateinit var server: MockWebServer
    private lateinit var dataSource: NoticeRemoteDataSource

    @Before
    fun setUp() {
        server = MockWebServer().apply { start() }
        val json = Json { ignoreUnknownKeys = true }
        val retrofit = Retrofit.Builder()
            .baseUrl(server.url("/api/v1/"))
            .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
            .build()
        dataSource = NoticeRemoteDataSource(retrofit.create(NoticeService::class.java))
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun getNotices_sendsOneGetAndDecodesCamelCaseFieldsAndBody() = runTest {
        server.enqueue(
            jsonResponse(
                """
                {
                  "notices": [
                    {
                      "id": "notice-1",
                      "title": "공지 제목",
                      "body": "첫 줄\n둘째 줄",
                      "imageUrl": "https://example.com/notice.png",
                      "createdAt": "2026-10-13T09:00:00+09:00",
                      "personal": true,
                      "unknownItemField": "ignored"
                    },
                    {"id": "notice-2", "personal": false}
                  ],
                  "unknownResponseField": "ignored"
                }
                """.trimIndent(),
            ),
        )

        val response = dataSource.getNotices()

        assertThat(response.notices).containsExactly(
            NoticeDto(
                id = "notice-1",
                title = "공지 제목",
                body = "첫 줄\n둘째 줄",
                imageUrl = "https://example.com/notice.png",
                createdAt = "2026-10-13T09:00:00+09:00",
                personal = true,
            ),
            NoticeDto(id = "notice-2", personal = false),
        ).inOrder()
        val request = server.takeRequest()
        assertThat(request.method).isEqualTo("GET")
        assertThat(request.path).isEqualTo("/api/v1/notices")
        assertThat(request.body.size).isEqualTo(0L)
        assertThat(server.requestCount).isEqualTo(1)
    }

    @Test
    fun getNotices_decodesMissingNoticesAsNull() = runTest {
        server.enqueue(jsonResponse("{}"))

        assertThat(dataSource.getNotices().notices).isNull()
    }

    @Test
    fun getNotices_decodesNullNoticesAsNull() = runTest {
        server.enqueue(jsonResponse("""{"notices":null}"""))

        assertThat(dataSource.getNotices().notices).isNull()
    }

    @Test
    fun getNotices_decodesEmptyNoticesAsEmptyList() = runTest {
        server.enqueue(jsonResponse("""{"notices":[]}"""))

        assertThat(dataSource.getNotices().notices).isEmpty()
    }

    @Test
    fun getNotices_decodesMissingItemFieldsWithNullDefaults() = runTest {
        server.enqueue(jsonResponse("""{"notices":[{}]}"""))

        val notices = requireNotNull(dataSource.getNotices().notices)
        assertThat(notices).hasSize(1)
        assertNullItemFields(notices.single())
    }

    @Test
    fun getNotices_decodesExplicitNullItemFields() = runTest {
        server.enqueue(
            jsonResponse(
                """
                {"notices":[{
                  "id":null,"title":null,"body":null,
                  "imageUrl":null,"createdAt":null,"personal":null
                }]}
                """.trimIndent(),
            ),
        )

        val notices = requireNotNull(dataSource.getNotices().notices)
        assertThat(notices).hasSize(1)
        assertNullItemFields(notices.single())
    }

    @Test
    fun getNotices_propagatesClientErrorWithCoreStatusAndRawCode() {
        server.enqueue(jsonResponse("""{"message":"bad request"}""", code = 400))

        val failure = assertThrows(HttpResponseException::class.java) {
            runBlocking { dataSource.getNotices() }
        }

        assertThat(failure.status).isEqualTo(HttpResponseStatus.BadRequest)
        assertThat(failure.rawCode).isEqualTo(400)
        assertThat(failure.cause?.message).isEqualTo("""{"message":"bad request"}""")
        assertThat(failure.errorRequestUrl).isEqualTo(server.url("/api/v1/notices").toString())
    }

    @Test
    fun getNotices_propagatesServerErrorWithCoreStatusAndRawCode() {
        server.enqueue(jsonResponse("unavailable", code = 503))

        val failure = assertThrows(HttpResponseException::class.java) {
            runBlocking { dataSource.getNotices() }
        }

        assertThat(failure.status).isEqualTo(HttpResponseStatus.ServiceUnavailable)
        assertThat(failure.rawCode).isEqualTo(503)
    }

    @Test
    fun getNotices_preservesRawCodeForUnknownHttpStatus() {
        server.enqueue(jsonResponse("teapot", code = 418))

        val failure = assertThrows(HttpResponseException::class.java) {
            runBlocking { dataSource.getNotices() }
        }

        assertThat(failure.status).isEqualTo(HttpResponseStatus.Unknown)
        assertThat(failure.rawCode).isEqualTo(418)
    }

    @Test
    fun getNotices_rejectsSuccessfulNullBodyThroughCheckResponse() {
        val noticeService = mockk<NoticeService>()
        coEvery { noticeService.getNotices() } returns Response.success<NoticeResponseDto>(null)
        val source = NoticeRemoteDataSource(noticeService)

        val failure = assertThrows(IllegalStateException::class.java) {
            runBlocking { source.getNotices() }
        }

        assertThat(failure).hasMessageThat().contains("Successful response with null body:")
        coVerify(exactly = 1) { noticeService.getNotices() }
    }

    @Test
    fun getNotices_rejectsNoContentThroughCheckResponse() {
        server.enqueue(MockResponse().setResponseCode(204))

        val failure = assertThrows(IllegalStateException::class.java) {
            runBlocking { dataSource.getNotices() }
        }

        assertThat(failure).hasMessageThat().contains("Successful response with null body:")
        assertThat(failure).hasMessageThat().contains(server.url("/api/v1/notices").toString())
    }

    @Test
    fun getNotices_propagatesTheSameIOExceptionInstance() {
        val noticeService = mockk<NoticeService>()
        val expected = IOException("offline")
        coEvery { noticeService.getNotices() } throws expected
        val source = NoticeRemoteDataSource(noticeService)

        val failure = assertThrows(IOException::class.java) {
            runBlocking { source.getNotices() }
        }

        assertThat(failure).isSameInstanceAs(expected)
        coVerify(exactly = 1) { noticeService.getNotices() }
    }

    @Test
    fun getNotices_propagatesMalformedJsonFailure() {
        server.enqueue(jsonResponse("""{"notices":[{"title":]}]}"""))

        assertThrows(SerializationException::class.java) {
            runBlocking { dataSource.getNotices() }
        }
    }

    private fun assertNullItemFields(notice: NoticeDto) {
        assertThat(notice.id).isNull()
        assertThat(notice.title).isNull()
        assertThat(notice.body).isNull()
        assertThat(notice.imageUrl).isNull()
        assertThat(notice.createdAt).isNull()
        assertThat(notice.personal).isNull()
    }

    private fun jsonResponse(body: String, code: Int = 200): MockResponse = MockResponse()
        .setResponseCode(code)
        .setHeader("Content-Type", "application/json")
        .setBody(body)
}
