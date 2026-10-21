package com.untangle.core.network.di

import com.google.common.truth.Truth.assertThat
import com.untangle.core.network.BuildConfig
import okhttp3.Authenticator
import okhttp3.FormBody
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Before
import org.junit.Test
import okio.Buffer
import okio.BufferedSink
import okio.GzipSink
import okio.buffer
import java.io.IOException

class NetworkPrivacyTest {
    private val server = MockWebServer()
    private val captured = mutableListOf<String>()
    private val clients = mutableListOf<OkHttpClient>()

    @Before
    fun setUp() {
        server.start()
    }

    @After
    fun tearDown() {
        server.shutdown()
        clients.forEach {
            it.connectionPool.evictAll()
            it.dispatcher.executorService.shutdown()
        }
    }

    @Test
    fun debugShowsBodiesButRedactsHeadersAndNestedSecretsWithoutChangingTraffic() {
        val input = """{"message":"내 할 일을 정리해 줘","accessToken":"request-access","items":[{"refresh_token":"request-refresh","password":"request-password","count":3}]}"""
        val output = """{"answer":"먼저 책상을 정리해 보세요","data":{"access_token":"response-access","refreshToken":"response-refresh","apiKey":"response-key"},"ok":true}"""
        server.enqueue(MockResponse().setHeader("Content-Type", "application/json")
            .setHeader("Set-Cookie", "session=cookie-secret").setBody(output))
        val request = Request.Builder().url(server.url("/chat?api_key=query-secret&page=2"))
            .header("Cookie", "session=request-cookie")
            .header("X-API-Key", "header-key")
            .post(input.toRequestBody("application/json".toMediaType())).build()

        client(enabled = true).newCall(request).execute().use {
            assertThat(it.body?.string()).isEqualTo(output)
            assertThat(it.header("Set-Cookie")).isEqualTo("session=cookie-secret")
        }
        val sent = server.takeRequest()
        assertThat(sent.getHeader("Authorization")).isEqualTo("Bearer request-bearer")
        assertThat(sent.getHeader("Cookie")).isEqualTo("session=request-cookie")
        assertThat(sent.getHeader("X-API-Key")).isEqualTo("header-key")
        assertThat(sent.path).contains("api_key=query-secret")
        assertThat(sent.body.readUtf8()).isEqualTo(input)
        val logs = captured.joinToString("\n")
        assertThat(logs).contains("POST")
        assertThat(logs).contains("200")
        assertThat(logs).contains("내 할 일을 정리해 줘")
        assertThat(logs).contains("먼저 책상을 정리해 보세요")
        assertThat(logs).contains("\"count\":3")
        assertThat(logs).contains("page=2")
        assertThat(logs).contains("[REDACTED]")
        listOf("request-bearer", "request-access", "request-refresh", "request-password",
            "response-access", "response-refresh", "response-key", "cookie-secret",
            "request-cookie", "header-key", "query-secret").forEach {
            assertThat(logs).doesNotContain(it)
        }
    }

    @Test
    fun disabledLoggingProducesNoOutputAndLeavesBodiesIntact() {
        val content = """{"message":"visible-only-on-wire","token":"wire-token"}"""
        server.enqueue(MockResponse().setHeader("Content-Type", "application/json").setBody(content))
        client(enabled = false).newCall(Request.Builder().url(server.url("/chat"))
            .post(content.toRequestBody("application/json".toMediaType())).build()).execute().use {
            assertThat(it.body?.string()).isEqualTo(content)
        }
        assertThat(server.takeRequest().body.readUtf8()).isEqualTo(content)
        assertThat(captured).isEmpty()
    }

    @Test
    fun defaultLoggingMatchesBuildType() {
        server.enqueue(MockResponse().setHeader("Content-Type", "application/json").setBody("{}"))
        val client = buildUntangleOkHttpClient(TokenProvider { "request-bearer" }, Authenticator.NONE,
            httpLogger = captured::add).also(clients::add)
        client.newCall(Request.Builder().url(server.url("/check")).build()).execute().close()
        assertThat(captured.isNotEmpty()).isEqualTo(BuildConfig.DEBUG)
    }

    @Test
    fun formSecretsAreRedactedButOrdinaryFieldsStayVisible() {
        server.enqueue(MockResponse().setHeader("Content-Type", "application/json").setBody("{}"))
        val body = FormBody.Builder().add("refresh_token", "form-secret")
            .add("message", "hello world").build()
        client(true).newCall(Request.Builder().url(server.url("/form")).post(body).build()).execute().close()
        assertThat(server.takeRequest().body.readUtf8()).contains("form-secret")
        val logs = captured.joinToString("\n")
        assertThat(logs).contains("hello")
        assertThat(logs).contains("[REDACTED]")
        assertThat(logs).doesNotContain("form-secret")
    }

    @Test
    fun malformedJsonIsOmittedInsteadOfFallingBackToRawText() {
        val content = "{\"accessToken\":\"malformed-secret\""
        server.enqueue(MockResponse().setHeader("Content-Type", "application/json").setBody(content))
        client(true).newCall(Request.Builder().url(server.url("/malformed"))
            .post(content.toRequestBody("application/json".toMediaType())).build()).execute().use {
            assertThat(it.body?.string()).isEqualTo(content)
        }
        assertThat(captured.joinToString("\n")).contains("omitted")
        assertThat(captured.joinToString("\n")).doesNotContain("malformed-secret")
    }

    @Test
    fun oversizedAndNonJsonResponsesAreOmittedWithoutConsumingCallerBody() {
        for ((type, content) in listOf(
            "application/json" to """{"message":"${"x".repeat(70_000)}","token":"tail-secret"}""",
            "text/plain" to "accessToken=plain-secret",
            "text/event-stream" to "data: stream-secret\n\n",
        )) {
            server.enqueue(MockResponse().setHeader("Content-Type", type).setBody(content))
            client(true).newCall(Request.Builder().url(server.url("/body")).build()).execute().use {
                assertThat(it.body?.string()).isEqualTo(content)
            }
        }
        val logs = captured.joinToString("\n")
        assertThat(logs).contains("omitted")
        listOf("tail-secret", "plain-secret", "stream-secret").forEach {
            assertThat(logs).doesNotContain(it)
        }
    }

    @Test
    fun gzipResponseIsReadableAndRedactedAfterTransparentDecompression() {
        val content = """{"message":"압축 응답도 읽기","refreshToken":"gzip-secret"}"""
        val compressed = Buffer()
        GzipSink(compressed).buffer().use { it.writeUtf8(content) }
        server.enqueue(MockResponse().setHeader("Content-Type", "application/json")
            .setHeader("Content-Encoding", "gzip").setBody(compressed))
        client(true).newCall(Request.Builder().url(server.url("/gzip")).build()).execute().use {
            assertThat(it.body?.string()).isEqualTo(content)
        }
        assertThat(captured.joinToString("\n")).contains("압축 응답도 읽기")
        assertThat(captured.joinToString("\n")).doesNotContain("gzip-secret")
    }

    @Test
    fun escapedKeysArraysAndSecretObjectsAreRedactedInErrorResponses() {
        val content = """[{"access\u0054oken":"escaped-secret","CLIENT-SECRET":{"value":"nested-secret"},"credentials":["array-secret"],"message":"입력값을 확인해 주세요","code":"INVALID_INPUT","status":400}]"""
        server.enqueue(MockResponse().setResponseCode(400).setHeader("Content-Type", "application/problem+json")
            .setBody(content))
        client(true).newCall(Request.Builder().url(server.url("/error")).build()).execute().use {
            assertThat(it.code).isEqualTo(400)
            assertThat(it.body?.string()).isEqualTo(content)
        }
        val logs = captured.joinToString("\n")
        assertThat(logs).contains("입력값을 확인해 주세요")
        assertThat(logs).contains("INVALID_INPUT")
        assertThat(logs).contains("400")
        listOf("escaped-secret", "nested-secret", "array-secret").forEach {
            assertThat(logs).doesNotContain(it)
        }
    }

    @Test
    fun oneShotRequestIsWrittenOnlyForTheNetwork() {
        var writes = 0
        val content = """{"token":"one-shot-secret"}"""
        val body = object : RequestBody() {
            override fun contentType() = "application/json".toMediaType()
            override fun contentLength() = content.toByteArray().size.toLong()
            override fun isOneShot() = true
            override fun writeTo(sink: BufferedSink) {
                writes++
                sink.writeUtf8(content)
            }
        }
        server.enqueue(MockResponse().setBody("{}"))
        client(true).newCall(Request.Builder().url(server.url("/once")).post(body).build()).execute().close()
        assertThat(writes).isEqualTo(1)
        assertThat(server.takeRequest().body.readUtf8()).isEqualTo(content)
        assertThat(captured.joinToString("\n")).doesNotContain("one-shot-secret")
    }

    @Test
    fun transportFailureIsRethrownWithoutLoggingItsSecretMessage() {
        val failure = IOException("https://example.test/?token=exception-secret")
        val client = client(true).newBuilder().addInterceptor { throw failure }.build().also(clients::add)
        val result = runCatching {
            client.newCall(Request.Builder().url(server.url("/fail")).build()).execute()
        }
        assertThat(result.exceptionOrNull()).isSameInstanceAs(failure)
        val logs = captured.joinToString("\n")
        assertThat(logs).contains("HTTP FAILED (IOException)")
        assertThat(logs).doesNotContain("exception-secret")
    }

    @Test
    fun loggerFailureDoesNotChangeNetworkSuccess() {
        val content = """{"message":"still delivered"}"""
        server.enqueue(MockResponse().setHeader("Content-Type", "application/json").setBody(content))
        val client = buildUntangleOkHttpClient(TokenProvider { "request-bearer" }, Authenticator.NONE,
            httpLoggingEnabled = true, httpLogger = { throw IllegalStateException("logger failure") })
            .also(clients::add)
        client.newCall(Request.Builder().url(server.url("/logger-failure")).build()).execute().use {
            assertThat(it.body?.string()).isEqualTo(content)
        }
    }

    @Test
    fun urlCredentialsEncodedSecretNamesAndFragmentsAreNotLogged() {
        server.enqueue(MockResponse().setBody("{}"))
        val url = server.url("/check?access%5Ftoken=query-encoded-secret&limit=5").newBuilder()
            .username("url-user-secret").password("url-password-secret").fragment("fragment-secret").build()
        client(true).newCall(Request.Builder().url(url).build()).execute().close()
        val logs = captured.joinToString("\n")
        assertThat(logs).contains("limit=5")
        listOf("query-encoded-secret", "url-user-secret", "url-password-secret", "fragment-secret").forEach {
            assertThat(logs).doesNotContain(it)
        }
    }

    @Test
    fun longKoreanAndEmojiBodiesFitLogcatChunksWithoutLosingCharacters() {
        val message = "가".repeat(2_000) + "🧑🏽‍💻".repeat(700)
        val content = """{"message":"$message","token":"long-body-secret"}"""
        server.enqueue(MockResponse().setHeader("Content-Type", "application/json").setBody(content))
        client(true).newCall(Request.Builder().url(server.url("/unicode")).build()).execute().use {
            assertThat(it.body?.string()).isEqualTo(content)
        }
        assertThat(captured.joinToString("")).contains(message)
        assertThat(captured.joinToString("")).doesNotContain("long-body-secret")
        captured.forEach { chunk ->
            assertThat(chunk.toByteArray(Charsets.UTF_8).size).isAtMost(3_000)
            assertThat(chunk.first().isLowSurrogate()).isFalse()
            assertThat(chunk.last().isHighSurrogate()).isFalse()
        }
    }

    private fun client(enabled: Boolean): OkHttpClient = buildUntangleOkHttpClient(
        TokenProvider { "request-bearer" }, Authenticator.NONE,
        httpLoggingEnabled = enabled, httpLogger = captured::add,
    ).also(clients::add)
}
